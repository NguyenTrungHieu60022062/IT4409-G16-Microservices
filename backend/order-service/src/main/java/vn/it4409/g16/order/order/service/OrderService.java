package vn.it4409.g16.order.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.order.client.CartClient;
import vn.it4409.g16.order.order.client.CartClient.CartLine;
import vn.it4409.g16.order.order.client.PaymentClient;
import vn.it4409.g16.order.order.client.PaymentClient.PaymentView;
import vn.it4409.g16.order.order.client.ProductClient;
import vn.it4409.g16.order.order.client.ProductClient.ProductSummary;
import vn.it4409.g16.order.order.client.ProductClient.ReservationResult;
import vn.it4409.g16.order.order.client.ProductServiceException;
import vn.it4409.g16.order.order.client.ShippingClient;
import vn.it4409.g16.order.order.client.ShippingClient.ShipmentView;
import vn.it4409.g16.order.order.dto.OrderDtos.CreateOrderRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderItemRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderResponse;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderSummaryResponse;
import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;
import vn.it4409.g16.order.order.repository.OrderRepository;
import vn.it4409.g16.order.web.ApiException;

/**
 * Luồng đặt hàng:
 * 1. Lấy giá + tồn kho từ Product Service (không tin giá từ client).
 * 2. Giữ hàng (reservation, hết hạn sau TTL của Product Service) -> nếu lỗi thì KHÔNG lưu đơn.
 * 3. Lưu đơn PENDING rồi tạo giao dịch PENDING ở Payment Service (lỗi chỉ ghi log, tạo lại khi xác nhận).
 * 4. Xác nhận -> bắt buộc có giao dịch (đơn thanh toán trước phải SUCCESS) -> confirm reservation
 *    (trừ kho thật) -> tạo đơn giao hàng ở Shipping Service. Đơn COD do admin xác nhận; đơn thanh toán trước tự
 *    xác nhận khi giao dịch SUCCESS (Payment Service báo sang, tác vụ kiểm tra lại làm dự phòng).
 * 5. SHIPPING bắt buộc có đơn giao hàng; COMPLETED với COD -> ghi nhận đã thu tiền.
 *    Đơn giao hàng DELIVERED -> đơn tự COMPLETED (Shipping Service báo sang, tác vụ kiểm tra lại làm dự phòng).
 * 6. Hủy/hết hạn -> release reservation và hủy giao dịch (đã thu tiền thì tạo yêu cầu hoàn tiền).
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final int MAX_LINES = 50;
    private static final int MAX_QUANTITY = 1000;
    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 200;

    private final OrderRepository orders;
    private final ProductClient products;
    private final CartClient carts;
    private final PaymentClient payments;
    private final ShippingClient shipping;
    private final OrderProperties properties;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    public OrderService(
            OrderRepository orders,
            ProductClient products,
            CartClient carts,
            PaymentClient payments,
            ShippingClient shipping,
            OrderProperties properties,
            PlatformTransactionManager transactionManager,
            ApplicationEventPublisher events
    ) {
        this.orders = orders;
        this.products = products;
        this.carts = carts;
        this.payments = payments;
        this.shipping = shipping;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
        this.events = events;
    }

    // ------------------------------------------------------------------ tạo đơn

    /**
     * Không đặt @Transactional ở đây: các lời gọi HTTP sang service khác không được giữ
     * kết nối DB. Chỉ bước lưu đơn chạy trong transaction riêng.
     */
    public OrderResponse createOrder(
            UUID userId,
            String bearerToken,
            String idempotencyKey,
            CreateOrderRequest request
    ) {
        String key = normalizeKey(idempotencyKey);
        if (key != null) {
            Optional<OrderResponse> existing = findByIdempotencyKey(userId, key);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        boolean fromCart = request.items() == null || request.items().isEmpty();
        Map<UUID, Integer> quantities = fromCart
                ? quantitiesFromCart(bearerToken)
                : quantitiesFromRequest(request.items());

        if (quantities.isEmpty()) {
            throw ApiException.badRequest(
                    "EMPTY_ORDER", "Đơn hàng phải có ít nhất một sản phẩm.", List.of());
        }
        if (quantities.size() > MAX_LINES) {
            throw ApiException.badRequest(
                    "TOO_MANY_ITEMS", "Mỗi đơn tối đa " + MAX_LINES + " sản phẩm khác nhau.", List.of());
        }

        Map<UUID, ProductSummary> catalog = products.getProducts(quantities.keySet());
        List<String> problems = new ArrayList<>();
        for (Map.Entry<UUID, Integer> line : quantities.entrySet()) {
            ProductSummary product = catalog.get(line.getKey());
            if (product == null) {
                problems.add("Sản phẩm " + line.getKey() + " không tồn tại hoặc đã ngừng bán.");
            } else if (product.availableQuantity() < line.getValue()) {
                problems.add("Sản phẩm \"" + product.name() + "\" chỉ còn "
                        + product.availableQuantity() + " trong kho.");
            }
        }
        if (!problems.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_ITEMS_UNAVAILABLE",
                    "Một số sản phẩm không thể đặt hàng.", problems);
        }

        UUID orderId = UUID.randomUUID();
        CustomerOrder order = new CustomerOrder(
                orderId,
                newOrderCode(),
                userId,
                request.receiverName().trim(),
                request.receiverPhone().trim(),
                request.shippingAddress().trim(),
                blankToNull(request.note()),
                key);
        order.choosePaymentMethod(request.paymentMethod());

        for (Map.Entry<UUID, Integer> line : quantities.entrySet()) {
            ProductSummary product = catalog.get(line.getKey());
            order.addItem(product.id(), product.name(), product.sku(), product.price(), line.getValue());
        }
        order.calculateSubtotal();
        order.applyShippingFee(shippingFeeFor(order.getSubtotal()));

        ReservationResult reservation;
        try {
            reservation = products.reserve(orderId, "order-" + orderId, quantities);
        } catch (ProductServiceException e) {
            throw rejectReservation(e);
        }

        order.attachReservation(reservation.id(), reservation.expiresAt());
        order.recordCreated(userId);

        OrderResponse response;
        try {
            response = tx.execute(status -> OrderResponse.from(orders.saveAndFlush(order)));
        } catch (DataIntegrityViolationException e) {
            // Hai request cùng Idempotency-Key chạy song song: giữ đơn tạo trước, trả lại số hàng đã giữ của đơn này.
            releaseQuietly(reservation.id());
            if (key != null) {
                Optional<OrderResponse> existing = findByIdempotencyKey(userId, key);
                if (existing.isPresent()) {
                    return existing.get();
                }
            }
            throw e;
        } catch (RuntimeException e) {
            releaseQuietly(reservation.id());
            throw e;
        }

        if (fromCart) {
            carts.clear(bearerToken);
        }
        events.publishEvent(OrderStatusChanged.of(order, null));
        return createPaymentQuietly(order, response);
    }

    /** Đơn đã lưu thành công; lỗi Payment Service không làm hỏng đơn vì sẽ tạo lại khi xác nhận. */
    private OrderResponse createPaymentQuietly(CustomerOrder order, OrderResponse saved) {
        PaymentView payment;
        try {
            payment = payments.ensurePayment(
                    order.getId(), order.getUserId(), order.getTotalAmount(), order.getPaymentMethod());
        } catch (RuntimeException e) {
            log.warn("Chưa tạo được giao dịch cho đơn {}: {}", order.getOrderCode(), e.getMessage());
            return saved;
        }
        try {
            return tx.execute(status -> orders.findById(order.getId())
                    .map(o -> {
                        o.attachPayment(payment.id());
                        return OrderResponse.from(o);
                    })
                    .orElse(saved));
        } catch (RuntimeException e) {
            log.warn("Không lưu được paymentId cho đơn {}: {}", order.getOrderCode(), e.getMessage());
            return saved;
        }
    }

    // ------------------------------------------------------------------ đọc

    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> listMyOrders(UUID userId, OrderStatus status, Integer limit) {
        Pageable page = PageRequest.of(0, clampLimit(limit));
        List<CustomerOrder> result = status == null
                ? orders.findByUserIdOrderByCreatedAtDesc(userId, page)
                : orders.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status, page);
        return result.stream().map(OrderSummaryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(UUID userId, UUID orderId) {
        // Đơn của người khác cũng trả 404 để không lộ sự tồn tại của mã đơn.
        return orders.findByIdAndUserId(orderId, userId)
                .map(OrderResponse::from)
                .orElseThrow(OrderService::notFound);
    }

    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> listAllOrders(OrderStatus status, Integer limit) {
        Pageable page = PageRequest.of(0, clampLimit(limit));
        List<CustomerOrder> result = status == null
                ? orders.findAllByOrderByCreatedAtDesc(page)
                : orders.findByStatusOrderByCreatedAtDesc(status, page);
        return result.stream().map(OrderSummaryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(UUID orderId) {
        return orders.findById(orderId)
                .map(OrderResponse::from)
                .orElseThrow(OrderService::notFound);
    }

    // ------------------------------------------------------------------ đổi trạng thái

    @Transactional
    public OrderResponse cancelMyOrder(UUID userId, UUID orderId, String reason) {
        CustomerOrder order = orders.findByIdAndUserIdForUpdate(orderId, userId)
                .orElseThrow(OrderService::notFound);
        cancelLocked(order, userId, reasonOrDefault(reason, "Khách hàng hủy đơn"));
        publishIfChanged(order, OrderStatus.PENDING);
        return OrderResponse.from(order);
    }

    /**
     * noRollbackFor: khi xác nhận mà hàng đã hết hạn giữ, đơn được chuyển EXPIRED và vẫn phải
     * được lưu dù API trả lỗi 409 cho người gọi.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OrderResponse updateStatus(UUID actorId, UUID orderId, OrderStatus target, String reason) {
        CustomerOrder order = orders.findByIdForUpdate(orderId).orElseThrow(OrderService::notFound);
        OrderStatus before = order.getStatus();
        try {
            applyStatus(order, actorId, target, reason);
        } finally {
            // Cả khi ném ApiException (vd. xác nhận lúc đã hết hạn giữ hàng -> EXPIRED vẫn được lưu).
            // Transaction rollback thì sự kiện bị bỏ, không gửi thông báo.
            publishIfChanged(order, before);
        }
        return OrderResponse.from(order);
    }

    private void applyStatus(CustomerOrder order, UUID actorId, OrderStatus target, String reason) {
        switch (target) {
            case CONFIRMED -> confirmLocked(order, actorId, reason);
            case CANCELLED -> cancelLocked(order, actorId, reasonOrDefault(reason, "Quản trị viên hủy đơn"));
            case SHIPPING -> {
                requireTransition(order, OrderStatus.SHIPPING);
                ensureShipment(order);
                order.transitionTo(OrderStatus.SHIPPING, actorId, reasonOrDefault(reason, "Bắt đầu giao hàng"));
            }
            case COMPLETED -> {
                requireTransition(order, OrderStatus.COMPLETED);
                completeLocked(order, actorId, reasonOrDefault(reason, "Hoàn tất đơn hàng"));
            }
            case PENDING, EXPIRED -> throw ApiException.of(
                    HttpStatus.CONFLICT,
                    "INVALID_ORDER_TRANSITION",
                    "Không thể chuyển thủ công sang trạng thái " + target + ".");
        }
    }

    /** Phát OrderStatusChanged nếu trạng thái đơn đã đổi (xử lý sau khi commit, xem CustomerNotifier). */
    private void publishIfChanged(CustomerOrder order, OrderStatus before) {
        if (order.getStatus() != before) {
            events.publishEvent(OrderStatusChanged.of(order, before));
        }
    }

    private void confirmLocked(CustomerOrder order, UUID actorId, String reason) {
        requireTransition(order, OrderStatus.CONFIRMED);

        // Bắt buộc có giao dịch trước khi trừ kho; đơn thanh toán trước phải thanh toán xong.
        PaymentView payment = payments.ensurePayment(
                order.getId(), order.getUserId(), order.getTotalAmount(), order.getPaymentMethod());
        order.attachPayment(payment.id());
        if (order.getPaymentMethod() != PaymentMethod.COD && !payment.isPaid()) {
            throw ApiException.conflict("PAYMENT_NOT_COMPLETED",
                    "Đơn thanh toán trước (" + order.getPaymentMethod() + ") chưa được thanh toán.");
        }

        try {
            products.confirmReservation(order.getReservationId());
        } catch (ProductServiceException e) {
            if ("RESERVATION_EXPIRED".equals(e.code())) {
                releaseQuietly(order.getReservationId());
                order.transitionTo(OrderStatus.EXPIRED, null, "Hết thời gian giữ hàng");
                cancelPaymentQuietly(order, "Đơn hết thời gian giữ hàng");
                throw ApiException.conflict("ORDER_EXPIRED",
                        "Đơn đã quá thời gian giữ hàng nên đã chuyển sang hết hạn.");
            }
            throw ApiException.conflict("RESERVATION_CONFIRM_FAILED",
                    "Không xác nhận được tồn kho cho đơn này.");
        }
        // Kho đã trừ thật nên lỗi đơn giao hàng không chặn xác nhận; sẽ tạo lại khi chuyển SHIPPING.
        try {
            ensureShipment(order);
        } catch (RuntimeException e) {
            log.warn("Chưa tạo được đơn giao hàng cho đơn {}: {}", order.getOrderCode(), e.getMessage());
        }
        order.transitionTo(OrderStatus.CONFIRMED, actorId, reasonOrDefault(reason, "Xác nhận đơn hàng"));
    }

    private void completeLocked(CustomerOrder order, UUID actorId, String reason) {
        if (order.getPaymentMethod() == PaymentMethod.COD) {
            payments.completePayment(order.getId(), "Thu tiền khi giao hàng - đơn " + order.getOrderCode());
        }
        order.transitionTo(OrderStatus.COMPLETED, actorId, reason);
    }

    // ------------------------------------------------------------------ đồng bộ từ thanh toán

    /**
     * Payment Service báo trạng thái giao dịch (hoặc tác vụ kiểm tra lại đọc được): SUCCESS -> đơn thanh toán trước
     * đang PENDING tự chuyển CONFIRMED. confirmLocked đọc lại giao dịch từ Payment Service nên không
     * tin riêng lời báo. Đơn đã CANCELLED/EXPIRED -> gọi hủy giao dịch để Payment Service tạo yêu cầu hoàn
     * tiền (trường hợp lần hủy trước bị lỗi). COD, trạng thái khác thì bỏ qua; gọi lại nhiều lần là an toàn.
     * noRollbackFor: giống updateStatus, đơn hết hạn giữ hàng vẫn phải được lưu EXPIRED.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OrderResponse syncPaymentStatus(UUID orderId, String paymentStatus) {
        CustomerOrder order = orders.findByIdForUpdate(orderId).orElseThrow(OrderService::notFound);
        OrderStatus before = order.getStatus();
        if (paymentStatus == null || !"SUCCESS".equalsIgnoreCase(paymentStatus.trim())
                || order.getPaymentMethod() == PaymentMethod.COD) {
            return OrderResponse.from(order);
        }
        if (before == OrderStatus.CANCELLED || before == OrderStatus.EXPIRED) {
            payments.cancelPayment(orderId, "Khách thanh toán khi đơn đã hủy hoặc hết hạn");
        } else if (before == OrderStatus.PENDING) {
            try {
                confirmLocked(order, null, "Tự động xác nhận: đơn đã được thanh toán");
            } finally {
                publishIfChanged(order, before);
            }
        }
        return OrderResponse.from(order);
    }

    /** Đơn thanh toán trước còn trong hạn giữ hàng: tác vụ kiểm tra lại dùng khi lời báo từ Payment Service bị lỡ. */
    @Transactional(readOnly = true)
    public List<UUID> findOrdersAwaitingPayment(int page, int size) {
        return orders.findIdsAwaitingPayment(
                OrderStatus.PENDING, PaymentMethod.COD, OffsetDateTime.now(), PageRequest.of(page, size));
    }

    // ------------------------------------------------------------------ đồng bộ từ đơn giao hàng

    /**
     * Shipping Service báo trạng thái đơn giao hàng (hoặc tác vụ kiểm tra lại đọc được):
     * - đã lấy hàng / đang giao  -> đơn CONFIRMED chuyển SHIPPING;
     * - DELIVERED                -> đơn chuyển COMPLETED (qua SHIPPING nếu cần), COD ghi nhận đã thu tiền.
     * Trạng thái khác hoặc đơn đã ở trạng thái đích thì bỏ qua, nên gọi lại nhiều lần là an toàn.
     * Lỗi Payment Service khi ghi nhận COD làm rollback, đơn giữ nguyên để lần đồng bộ sau thử lại.
     */
    @Transactional
    public OrderResponse syncShipmentStatus(UUID orderId, String shipmentStatus) {
        CustomerOrder order = orders.findByIdForUpdate(orderId).orElseThrow(OrderService::notFound);
        OrderStatus before = order.getStatus();
        String status = shipmentStatus == null ? "" : shipmentStatus.trim().toUpperCase();
        switch (status) {
            case "PICKED_UP", "IN_TRANSIT", "OUT_FOR_DELIVERY" -> {
                if (order.getStatus() == OrderStatus.CONFIRMED) {
                    order.transitionTo(OrderStatus.SHIPPING, null, "Đơn vị vận chuyển đã lấy hàng");
                }
            }
            case "DELIVERED" -> {
                if (order.getStatus() == OrderStatus.CONFIRMED) {
                    order.transitionTo(OrderStatus.SHIPPING, null, "Đơn vị vận chuyển đã lấy hàng");
                }
                if (order.getStatus() == OrderStatus.SHIPPING) {
                    completeLocked(order, null, "Tự động hoàn tất: đơn giao hàng đã giao thành công");
                }
            }
            default -> {
                // WAITING_PICKUP, DELIVERY_FAILED, RETURNED...: admin tự xử lý trên đơn.
            }
        }
        // DELIVERED khi đơn đang CONFIRMED đi qua SHIPPING rồi COMPLETED: chỉ báo trạng thái cuối.
        publishIfChanged(order, before);
        return OrderResponse.from(order);
    }

    /** Đơn đang chờ giao có đơn giao hàng: tác vụ kiểm tra lại dùng khi lời báo từ Shipping Service bị lỡ. */
    @Transactional(readOnly = true)
    public List<UUID> findOrdersAwaitingDelivery(int page, int size) {
        return orders.findIdsWithShipment(
                List.of(OrderStatus.CONFIRMED, OrderStatus.SHIPPING), PageRequest.of(page, size));
    }

    private void ensureShipment(CustomerOrder order) {
        if (order.getShipmentId() != null) {
            return;
        }
        ShipmentView shipment = shipping.ensureShipment(order);
        order.attachShipment(shipment.id(), shipment.trackingCode());
    }

    private static void requireTransition(CustomerOrder order, OrderStatus target) {
        if (!order.getStatus().canTransitionTo(target)) {
            throw ApiException.of(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Không thể chuyển đơn từ " + order.getStatus() + " sang " + target + ".");
        }
    }

    /** Hủy giao dịch của đơn; lỗi chỉ ghi log để không chặn việc hủy đơn và trả lại số hàng đã giữ. */
    private void cancelPaymentQuietly(CustomerOrder order, String reason) {
        try {
            payments.cancelPayment(order.getId(), reason);
        } catch (RuntimeException e) {
            log.warn("Không hủy được giao dịch của đơn {}: {}", order.getOrderCode(), e.getMessage());
        }
    }

    private void cancelLocked(CustomerOrder order, UUID actorId, String reason) {
        if (order.getStatus() != OrderStatus.PENDING) {
            throw ApiException.of(HttpStatus.CONFLICT, "ORDER_NOT_CANCELLABLE",
                    "Chỉ hủy được đơn đang chờ xác nhận (PENDING).");
        }
        try {
            products.releaseReservation(order.getReservationId());
        } catch (ProductServiceException e) {
            if (e.status() == 404) {
                log.warn("Reservation {} của đơn {} không còn ở Product Service, tiếp tục hủy đơn.",
                        order.getReservationId(), order.getOrderCode());
            } else {
                throw ApiException.conflict("RESERVATION_RELEASE_FAILED",
                        "Không trả lại được số hàng đã giữ cho đơn này.");
            }
        }
        order.transitionTo(OrderStatus.CANCELLED, actorId, reason);
        cancelPaymentQuietly(order, reason);
    }

    // ------------------------------------------------------------------ hết hạn giữ hàng

    @Transactional(readOnly = true)
    public List<UUID> findDueOrderIds(int batchSize) {
        return orders.findExpiredIds(OrderStatus.PENDING, OffsetDateTime.now(), PageRequest.of(0, batchSize));
    }

    /** Trả true nếu đơn đã được chuyển sang EXPIRED. */
    @Transactional
    public boolean expireIfDue(UUID orderId) {
        CustomerOrder order = orders.findByIdForUpdate(orderId).orElse(null);
        if (order == null
                || order.getStatus() != OrderStatus.PENDING
                || order.getReservationExpiresAt() == null
                || order.getReservationExpiresAt().isAfter(OffsetDateTime.now())) {
            return false;
        }
        try {
            products.releaseReservation(order.getReservationId());
        } catch (ProductServiceException e) {
            if (e.status() != 404) {
                log.warn("Không trả lại được số hàng đã giữ, reservation {} của đơn {}: {} ({})",
                        order.getReservationId(), order.getOrderCode(), e.code(), e.status());
                return false;
            }
        }
        order.transitionTo(OrderStatus.EXPIRED, null, "Hết thời gian giữ hàng");
        cancelPaymentQuietly(order, "Đơn hết thời gian giữ hàng");
        publishIfChanged(order, OrderStatus.PENDING);
        return true;
    }

    // ------------------------------------------------------------------ helpers

    private Optional<OrderResponse> findByIdempotencyKey(UUID userId, String key) {
        return Optional.ofNullable(tx.execute(status ->
                orders.findByUserIdAndIdempotencyKey(userId, key)
                        .map(OrderResponse::from)
                        .orElse(null)));
    }

    private Map<UUID, Integer> quantitiesFromRequest(List<OrderItemRequest> items) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        for (OrderItemRequest item : items) {
            addQuantity(quantities, item.productId(), item.quantity());
        }
        return quantities;
    }

    private Map<UUID, Integer> quantitiesFromCart(String bearerToken) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        for (CartLine line : carts.getItems(bearerToken)) {
            addQuantity(quantities, line.productId(), line.quantity());
        }
        return quantities;
    }

    private static void addQuantity(Map<UUID, Integer> quantities, UUID productId, int quantity) {
        int merged = quantities.merge(productId, quantity, Integer::sum);
        if (merged > MAX_QUANTITY) {
            throw ApiException.badRequest("QUANTITY_TOO_LARGE",
                    "Số lượng mỗi sản phẩm tối đa " + MAX_QUANTITY + ".", List.of());
        }
    }

    private BigDecimal shippingFeeFor(BigDecimal subtotal) {
        BigDecimal threshold = properties.freeShippingThreshold();
        if (threshold != null && subtotal.compareTo(threshold) >= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal fee = properties.shippingFee() == null ? BigDecimal.ZERO : properties.shippingFee();
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    private static ApiException rejectReservation(ProductServiceException e) {
        if (e.status() == 409 || e.status() == 404) {
            if ("INSUFFICIENT_INVENTORY".equals(e.code())) {
                return ApiException.conflict("INSUFFICIENT_INVENTORY",
                        "Không đủ hàng trong kho cho một hoặc nhiều sản phẩm.");
            }
            return ApiException.conflict("INVENTORY_RESERVATION_FAILED",
                    "Không thể giữ hàng cho đơn này. Vui lòng kiểm tra lại giỏ hàng.");
        }
        log.error("Product Service từ chối yêu cầu giữ hàng: status={} code={}", e.status(), e.code());
        return ApiException.of(HttpStatus.BAD_GATEWAY, "PRODUCT_SERVICE_ERROR",
                "Không thể giữ hàng do lỗi từ Product Service.");
    }

    private void releaseQuietly(UUID reservationId) {
        if (reservationId == null) {
            return;
        }
        try {
            products.releaseReservation(reservationId);
        } catch (RuntimeException e) {
            // Reservation sẽ tự hết hạn sau TTL ở Product Service
            log.warn("Không trả lại được số hàng đã giữ, reservation {}: {}", reservationId, e.getMessage());
        }
    }

    private static String newOrderCode() {
        StringBuilder suffix = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            suffix.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return "ORD" + LocalDate.now().format(CODE_DATE) + "-" + suffix;
    }

    private static String normalizeKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String key = idempotencyKey.trim();
        if (key.length() > 100) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key tối đa 100 ký tự.", List.of());
        }
        return key;
    }

    private static int clampLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String reasonOrDefault(String reason, String fallback) {
        return reason == null || reason.isBlank() ? fallback : reason.trim();
    }

    private static ApiException notFound() {
        return ApiException.notFound("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
    }
}
