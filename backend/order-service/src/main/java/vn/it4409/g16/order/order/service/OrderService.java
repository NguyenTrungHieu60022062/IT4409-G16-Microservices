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
import vn.it4409.g16.order.order.client.ProductClient;
import vn.it4409.g16.order.order.client.ProductClient.ProductSummary;
import vn.it4409.g16.order.order.client.ProductClient.ReservationResult;
import vn.it4409.g16.order.order.client.ProductServiceException;
import vn.it4409.g16.order.order.dto.OrderDtos.CreateOrderRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderItemRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderResponse;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderSummaryResponse;
import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.repository.OrderRepository;
import vn.it4409.g16.order.web.ApiException;

/**
 * Luồng đặt hàng:
 * 1. Lấy giá + tồn kho từ Product Service (không tin giá từ client).
 * 2. Giữ hàng (reservation, hết hạn sau TTL của Product Service) -> nếu lỗi thì KHÔNG lưu đơn.
 * 3. Lưu đơn PENDING. Admin xác nhận -> confirm reservation (trừ kho thật); hủy/hết hạn -> release.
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
    private final OrderProperties properties;
    private final TransactionTemplate tx;

    public OrderService(
            OrderRepository orders,
            ProductClient products,
            CartClient carts,
            OrderProperties properties,
            PlatformTransactionManager transactionManager
    ) {
        this.orders = orders;
        this.products = products;
        this.carts = carts;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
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
            // Hai request cùng Idempotency-Key chạy song song: giữ đơn tạo trước, nhả hàng của đơn này.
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
        return response;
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
        return OrderResponse.from(order);
    }

    /**
     * noRollbackFor: khi xác nhận mà hàng đã hết hạn giữ, đơn được chuyển EXPIRED và vẫn phải
     * được lưu dù API trả lỗi 409 cho người gọi.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OrderResponse updateStatus(UUID actorId, UUID orderId, OrderStatus target, String reason) {
        CustomerOrder order = orders.findByIdForUpdate(orderId).orElseThrow(OrderService::notFound);

        switch (target) {
            case CONFIRMED -> confirmLocked(order, actorId, reason);
            case CANCELLED -> cancelLocked(order, actorId, reasonOrDefault(reason, "Quản trị viên hủy đơn"));
            case SHIPPING -> order.transitionTo(OrderStatus.SHIPPING, actorId, reasonOrDefault(reason, "Bắt đầu giao hàng"));
            case COMPLETED -> order.transitionTo(OrderStatus.COMPLETED, actorId, reasonOrDefault(reason, "Hoàn tất đơn hàng"));
            case PENDING, EXPIRED -> throw ApiException.of(
                    HttpStatus.CONFLICT,
                    "INVALID_ORDER_TRANSITION",
                    "Không thể chuyển thủ công sang trạng thái " + target + ".");
        }
        return OrderResponse.from(order);
    }

    private void confirmLocked(CustomerOrder order, UUID actorId, String reason) {
        if (!order.getStatus().canTransitionTo(OrderStatus.CONFIRMED)) {
            throw ApiException.of(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Không thể chuyển đơn từ " + order.getStatus() + " sang CONFIRMED.");
        }
        try {
            products.confirmReservation(order.getReservationId());
        } catch (ProductServiceException e) {
            if ("RESERVATION_EXPIRED".equals(e.code())) {
                releaseQuietly(order.getReservationId());
                order.transitionTo(OrderStatus.EXPIRED, null, "Hết thời gian giữ hàng");
                throw ApiException.conflict("ORDER_EXPIRED",
                        "Đơn đã quá thời gian giữ hàng nên đã chuyển sang hết hạn.");
            }
            throw ApiException.conflict("RESERVATION_CONFIRM_FAILED",
                    "Không xác nhận được tồn kho cho đơn này.");
        }
        order.transitionTo(OrderStatus.CONFIRMED, actorId, reasonOrDefault(reason, "Xác nhận đơn hàng"));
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
                        "Không nhả được tồn kho cho đơn này.");
            }
        }
        order.transitionTo(OrderStatus.CANCELLED, actorId, reason);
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
                log.warn("Không nhả được reservation {} của đơn {}: {} ({})",
                        order.getReservationId(), order.getOrderCode(), e.code(), e.status());
                return false;
            }
        }
        order.transitionTo(OrderStatus.EXPIRED, null, "Hết thời gian giữ hàng");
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
            log.warn("Không nhả được reservation {}: {}", reservationId, e.getMessage());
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
