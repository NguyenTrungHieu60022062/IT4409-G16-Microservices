package vn.it4409.g16.order.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.order.client.CartClient;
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
import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;
import vn.it4409.g16.order.order.repository.OrderRepository;
import vn.it4409.g16.order.order.service.OrderService;
import vn.it4409.g16.order.order.service.OrderStatusChanged;
import vn.it4409.g16.order.web.ApiException;

/** Luồng đơn hàng -> Payment Service / Shipping Service (các client được mock). */
class OrderPaymentShippingFlowTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();

    private OrderRepository orders;
    private ProductClient products;
    private PaymentClient payments;
    private ShippingClient shipping;
    private ApplicationEventPublisher events;
    private OrderService service;

    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        products = mock(ProductClient.class);
        payments = mock(PaymentClient.class);
        shipping = mock(ShippingClient.class);
        OrderProperties props = new OrderProperties(
                "http://auth/jwks", "iss", "aud", List.of("http://localhost:5173"),
                "http://product", "http://cart", "http://payment", "http://shipping", "G16-Mart Express",
                "token", new BigDecimal("30000"), new BigDecimal("500000"));
        service = new OrderService(orders, products, mock(CartClient.class), payments, shipping, props,
                mock(PlatformTransactionManager.class), events = mock(ApplicationEventPublisher.class));
    }

    // ------------------------------------------------------------------ đặt đơn

    @Test
    void createOrderCreatesPendingPaymentForOrderTotal() {
        UUID productId = stubCatalog();
        PaymentView payment = payment("PENDING", "BANK_TRANSFER");
        when(payments.ensurePayment(any(), eq(USER), any(), eq(PaymentMethod.BANK_TRANSFER))).thenReturn(payment);

        OrderResponse response = service.createOrder(USER, "jwt", null, request(productId, PaymentMethod.BANK_TRANSFER));

        verify(payments).ensurePayment(response.id(), USER, new BigDecimal("230000.00"), PaymentMethod.BANK_TRANSFER);
        assertEquals(payment.id(), response.paymentId());
        assertEquals(PaymentMethod.BANK_TRANSFER, response.paymentMethod());
        assertEquals(OrderStatus.PENDING, response.status());
        OrderStatusChanged created = onlyEvent();
        assertEquals(null, created.previous());
        assertEquals(OrderStatus.PENDING, created.status());
        assertEquals(USER, created.userId());
    }

    @Test
    void createOrderDefaultsToCodAndSurvivesPaymentServiceOutage() {
        UUID productId = stubCatalog();
        when(payments.ensurePayment(any(), any(), any(), any())).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_SERVICE_UNAVAILABLE", "down"));

        OrderResponse response = service.createOrder(USER, "jwt", null, request(productId, null));

        assertEquals(PaymentMethod.COD, response.paymentMethod());
        assertEquals(null, response.paymentId());
        verify(products, never()).releaseReservation(any());
    }

    // ------------------------------------------------------------------ xác nhận

    @Test
    void confirmPrepaidOrderRequiresSuccessfulPayment() {
        CustomerOrder order = storedOrder(PaymentMethod.E_WALLET);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("PENDING", "E_WALLET"));

        ApiException e = assertThrows(ApiException.class,
                () -> service.updateStatus(ADMIN, order.getId(), OrderStatus.CONFIRMED, null));

        assertEquals("PAYMENT_NOT_COMPLETED", e.code());
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verify(products, never()).confirmReservation(any());
        verify(shipping, never()).ensureShipment(any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void confirmPaidOrderConfirmsInventoryAndCreatesShipment() {
        CustomerOrder order = storedOrder(PaymentMethod.BANK_CARD);
        PaymentView paid = payment("SUCCESS", "BANK_CARD");
        when(payments.ensurePayment(order.getId(), USER, order.getTotalAmount(), PaymentMethod.BANK_CARD)).thenReturn(paid);
        ShipmentView shipment = new ShipmentView(UUID.randomUUID(), "SP-ABC", order.getId(), "WAITING_PICKUP");
        when(shipping.ensureShipment(order)).thenReturn(shipment);

        OrderResponse response = service.updateStatus(ADMIN, order.getId(), OrderStatus.CONFIRMED, null);

        verify(products).confirmReservation(order.getReservationId());
        assertEquals(OrderStatus.CONFIRMED, response.status());
        assertEquals(paid.id(), response.paymentId());
        assertEquals(shipment.id(), response.shipmentId());
        assertEquals("SP-ABC", response.trackingCode());
    }

    @Test
    void confirmCodOrderDoesNotNeedPaymentYet() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("PENDING", "COD"));
        when(shipping.ensureShipment(order)).thenReturn(new ShipmentView(UUID.randomUUID(), "SP-COD", order.getId(), "WAITING_PICKUP"));

        OrderResponse response = service.updateStatus(ADMIN, order.getId(), OrderStatus.CONFIRMED, null);

        assertEquals(OrderStatus.CONFIRMED, response.status());
        assertEquals("SP-COD", response.trackingCode());
    }

    @Test
    void shippingOutageDoesNotBlockConfirmButShipmentIsRequiredForShipping() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("PENDING", "COD"));
        when(shipping.ensureShipment(order)).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "SHIPPING_SERVICE_UNAVAILABLE", "down"));

        assertEquals(OrderStatus.CONFIRMED,
                service.updateStatus(ADMIN, order.getId(), OrderStatus.CONFIRMED, null).status());
        assertEquals(null, order.getShipmentId());

        ApiException e = assertThrows(ApiException.class,
                () -> service.updateStatus(ADMIN, order.getId(), OrderStatus.SHIPPING, null));
        assertEquals("SHIPPING_SERVICE_UNAVAILABLE", e.code());
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());

        doReturn(new ShipmentView(UUID.randomUUID(), "SP-RETRY", order.getId(), "WAITING_PICKUP")).when(shipping).ensureShipment(order);
        OrderResponse shipped = service.updateStatus(ADMIN, order.getId(), OrderStatus.SHIPPING, null);
        assertEquals(OrderStatus.SHIPPING, shipped.status());
        assertEquals("SP-RETRY", shipped.trackingCode());
    }

    // ------------------------------------------------------------------ hoàn tất / hủy

    @Test
    void completingCodOrderRecordsCollectedPayment() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        order.attachShipment(UUID.randomUUID(), "SP-1");
        order.transitionTo(OrderStatus.CONFIRMED, ADMIN, null);
        order.transitionTo(OrderStatus.SHIPPING, ADMIN, null);

        service.updateStatus(ADMIN, order.getId(), OrderStatus.COMPLETED, null);

        verify(payments).completePayment(eq(order.getId()), anyString());
        assertEquals(OrderStatus.COMPLETED, order.getStatus());
    }

    @Test
    void completingPrepaidOrderDoesNotTouchPayment() {
        CustomerOrder order = storedOrder(PaymentMethod.BANK_TRANSFER);
        order.attachShipment(UUID.randomUUID(), "SP-1");
        order.transitionTo(OrderStatus.CONFIRMED, ADMIN, null);
        order.transitionTo(OrderStatus.SHIPPING, ADMIN, null);

        service.updateStatus(ADMIN, order.getId(), OrderStatus.COMPLETED, null);

        verify(payments, never()).completePayment(any(), any());
    }

    @Test
    void cancellingOrderCancelsPaymentEvenIfPaymentServiceFails() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        when(orders.findByIdAndUserIdForUpdate(order.getId(), USER)).thenReturn(Optional.of(order));
        when(payments.cancelPayment(any(), any())).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_SERVICE_UNAVAILABLE", "down"));

        service.cancelMyOrder(USER, order.getId(), "Đổi ý");

        verify(products).releaseReservation(order.getReservationId());
        verify(payments).cancelPayment(order.getId(), "Đổi ý");
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        OrderStatusChanged event = onlyEvent();
        assertEquals(OrderStatus.CANCELLED, event.status());
        assertEquals("Đổi ý", event.reason());
    }

    @Test
    void expiringOrderCancelsPayment() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        order.attachReservation(order.getReservationId(), OffsetDateTime.now().minusMinutes(1));

        assertEquals(true, service.expireIfDue(order.getId()));
        verify(payments).cancelPayment(eq(order.getId()), anyString());
        assertEquals(OrderStatus.EXPIRED, onlyEvent().status());
    }

    // ------------------------------------------------------------------ đồng bộ từ thanh toán

    @Test
    void paidPrepaidOrderIsConfirmedAutomaticallyAndOnlyOnce() {
        CustomerOrder order = storedOrder(PaymentMethod.BANK_CARD);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("SUCCESS", "BANK_CARD"));
        when(shipping.ensureShipment(order)).thenReturn(
                new ShipmentView(UUID.randomUUID(), "SP-AUTO", order.getId(), "WAITING_PICKUP"));

        OrderResponse response = service.syncPaymentStatus(order.getId(), "SUCCESS");
        service.syncPaymentStatus(order.getId(), "SUCCESS");

        assertEquals(OrderStatus.CONFIRMED, response.status());
        assertEquals("SP-AUTO", response.trackingCode());
        verify(products, times(1)).confirmReservation(order.getReservationId());
        assertEquals(OrderStatus.CONFIRMED, onlyEvent().status());
    }

    @Test
    void paymentReportIsVerifiedAgainstPaymentService() {
        CustomerOrder order = storedOrder(PaymentMethod.E_WALLET);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("PENDING", "E_WALLET"));

        ApiException e = assertThrows(ApiException.class,
                () -> service.syncPaymentStatus(order.getId(), "SUCCESS"));

        assertEquals("PAYMENT_NOT_COMPLETED", e.code());
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verify(products, never()).confirmReservation(any());
    }

    @Test
    void paymentSyncIgnoresCodAndOtherStatusesAndRefundsClosedOrders() {
        CustomerOrder cod = storedOrder(PaymentMethod.COD);
        service.syncPaymentStatus(cod.getId(), "SUCCESS");
        assertEquals(OrderStatus.PENDING, cod.getStatus());

        CustomerOrder unpaid = storedOrder(PaymentMethod.BANK_CARD);
        service.syncPaymentStatus(unpaid.getId(), "FAILED");
        assertEquals(OrderStatus.PENDING, unpaid.getStatus());

        CustomerOrder cancelled = storedOrder(PaymentMethod.BANK_CARD);
        cancelled.transitionTo(OrderStatus.CANCELLED, USER, null);
        service.syncPaymentStatus(cancelled.getId(), "SUCCESS");
        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        // Tiền về khi đơn đã đóng -> nhờ Payment Service tạo yêu cầu hoàn tiền.
        verify(payments, times(1)).cancelPayment(any(), anyString());
        verify(payments).cancelPayment(eq(cancelled.getId()), anyString());

        verify(products, never()).confirmReservation(any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void paidOrderWithExpiredReservationExpiresAndRequestsRefund() {
        CustomerOrder order = storedOrder(PaymentMethod.BANK_CARD);
        when(payments.ensurePayment(any(), any(), any(), any())).thenReturn(payment("SUCCESS", "BANK_CARD"));
        doThrow(new ProductServiceException(409, "RESERVATION_EXPIRED", "expired"))
                .when(products).confirmReservation(order.getReservationId());

        ApiException e = assertThrows(ApiException.class,
                () -> service.syncPaymentStatus(order.getId(), "SUCCESS"));

        assertEquals("ORDER_EXPIRED", e.code());
        verify(payments).cancelPayment(eq(order.getId()), anyString());
        assertEquals(OrderStatus.EXPIRED, onlyEvent().status());
    }

    // ------------------------------------------------------------------ đồng bộ từ đơn giao hàng

    @Test
    void deliveredShipmentCompletesShippingCodOrderAndCollectsPayment() {
        CustomerOrder order = shippingOrder(PaymentMethod.COD);

        OrderResponse response = service.syncShipmentStatus(order.getId(), "DELIVERED");

        assertEquals(OrderStatus.COMPLETED, response.status());
        verify(payments).completePayment(eq(order.getId()), anyString());
    }

    @Test
    void deliveredShipmentCompletesConfirmedPrepaidOrderViaShipping() {
        CustomerOrder order = storedOrder(PaymentMethod.BANK_CARD);
        order.attachShipment(UUID.randomUUID(), "SP-1");
        order.transitionTo(OrderStatus.CONFIRMED, ADMIN, null);

        service.syncShipmentStatus(order.getId(), "delivered");

        assertEquals(OrderStatus.COMPLETED, order.getStatus());
        assertEquals(List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.SHIPPING, OrderStatus.COMPLETED),
                order.getEvents().stream().map(e -> e.getToStatus()).toList());
        verify(payments, never()).completePayment(any(), any());
        OrderStatusChanged event = onlyEvent();
        assertEquals(OrderStatus.CONFIRMED, event.previous());
        assertEquals(OrderStatus.COMPLETED, event.status());
    }

    @Test
    void pickedUpShipmentMovesConfirmedOrderToShipping() {
        CustomerOrder order = storedOrder(PaymentMethod.COD);
        order.attachShipment(UUID.randomUUID(), "SP-1");
        order.transitionTo(OrderStatus.CONFIRMED, ADMIN, null);

        service.syncShipmentStatus(order.getId(), "PICKED_UP");

        assertEquals(OrderStatus.SHIPPING, order.getStatus());
        verify(payments, never()).completePayment(any(), any());
    }

    @Test
    void shipmentSyncIsIdempotentAndIgnoresOtherStatuses() {
        CustomerOrder completed = shippingOrder(PaymentMethod.COD);
        service.syncShipmentStatus(completed.getId(), "DELIVERED");
        service.syncShipmentStatus(completed.getId(), "DELIVERED");
        verify(payments).completePayment(eq(completed.getId()), anyString());
        assertEquals(OrderStatus.COMPLETED, onlyEvent().status());

        CustomerOrder failed = shippingOrder(PaymentMethod.COD);
        service.syncShipmentStatus(failed.getId(), "DELIVERY_FAILED");
        service.syncShipmentStatus(failed.getId(), "RETURNED");
        assertEquals(OrderStatus.SHIPPING, failed.getStatus());

        CustomerOrder pending = storedOrder(PaymentMethod.COD);
        service.syncShipmentStatus(pending.getId(), "DELIVERED");
        assertEquals(OrderStatus.PENDING, pending.getStatus());
    }

    @Test
    void deliveredShipmentKeepsOrderShippingWhenCodPaymentFails() {
        CustomerOrder order = shippingOrder(PaymentMethod.COD);
        when(payments.completePayment(any(), any())).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_SERVICE_UNAVAILABLE", "down"));

        assertThrows(ApiException.class, () -> service.syncShipmentStatus(order.getId(), "DELIVERED"));
        assertEquals(OrderStatus.SHIPPING, order.getStatus());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void shipmentSyncReturns404ForUnknownOrder() {
        ApiException e = assertThrows(ApiException.class,
                () -> service.syncShipmentStatus(UUID.randomUUID(), "DELIVERED"));
        assertEquals("ORDER_NOT_FOUND", e.code());
    }

    // ------------------------------------------------------------------ helpers

    /** Sự kiện OrderStatusChanged duy nhất đã phát (thất bại nếu có 0 hoặc nhiều hơn 1). */
    private OrderStatusChanged onlyEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events, times(1)).publishEvent(captor.capture());
        return (OrderStatusChanged) captor.getValue();
    }

    private CustomerOrder shippingOrder(PaymentMethod method) {
        CustomerOrder order = storedOrder(method);
        order.attachShipment(UUID.randomUUID(), "SP-1");
        order.transitionTo(OrderStatus.CONFIRMED, ADMIN, null);
        order.transitionTo(OrderStatus.SHIPPING, ADMIN, null);
        return order;
    }

    private UUID stubCatalog() {
        UUID productId = UUID.randomUUID();
        when(products.getProducts(any())).thenReturn(Map.of(productId,
                new ProductSummary(productId, "Tai nghe", "SKU-1", new BigDecimal("100000.00"), null, 10)));
        when(products.reserve(any(), anyString(), anyMap())).thenAnswer(inv -> new ReservationResult(
                UUID.randomUUID(), inv.getArgument(0), "RESERVED", OffsetDateTime.now().plusMinutes(15)));
        when(orders.saveAndFlush(any())).thenAnswer(inv -> {
            CustomerOrder saved = inv.getArgument(0);
            when(orders.findById(saved.getId())).thenReturn(Optional.of(saved));
            return saved;
        });
        return productId;
    }

    private static CreateOrderRequest request(UUID productId, PaymentMethod method) {
        return new CreateOrderRequest("Nguyen Van A", "0912345678", "Ha Noi", null,
                List.of(new OrderItemRequest(productId, 2)), method);
    }

    private CustomerOrder storedOrder(PaymentMethod method) {
        CustomerOrder order = new CustomerOrder(UUID.randomUUID(), "ORD20261214-ABCDEF", USER,
                "Nguyen Van A", "0912345678", "Ha Noi", null, null);
        order.addItem(UUID.randomUUID(), "Tai nghe", "SKU-1", new BigDecimal("100000.00"), 2);
        order.calculateSubtotal();
        order.applyShippingFee(new BigDecimal("30000.00"));
        order.choosePaymentMethod(method);
        order.attachReservation(UUID.randomUUID(), OffsetDateTime.now().plusMinutes(15));
        order.recordCreated(USER);
        when(orders.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));
        return order;
    }

    private static PaymentView payment(String status, String method) {
        return new PaymentView(UUID.randomUUID(), "G16-X", null, null, method, status);
    }
}
