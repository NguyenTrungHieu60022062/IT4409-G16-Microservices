package vn.it4409.g16.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.web.ApiException;

class OrderStatusTest {

    private static CustomerOrder newOrder() {
        CustomerOrder order = new CustomerOrder(
                UUID.randomUUID(), "ORD20260101-ABC234", UUID.randomUUID(),
                "Nguyen Van A", "0912345678", "Ha Noi", null, null);
        order.addItem(UUID.randomUUID(), "Tai nghe", "SKU-1", new BigDecimal("150000.00"), 2);
        order.addItem(UUID.randomUUID(), "Chuot", "SKU-2", new BigDecimal("99000.00"), 1);
        order.calculateSubtotal();
        order.applyShippingFee(new BigDecimal("30000.00"));
        return order;
    }

    @Test
    void happyPathIsAllowed() {
        assertTrue(OrderStatus.PENDING.canTransitionTo(OrderStatus.CONFIRMED));
        assertTrue(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.SHIPPING));
        assertTrue(OrderStatus.SHIPPING.canTransitionTo(OrderStatus.COMPLETED));
        assertTrue(OrderStatus.PENDING.canTransitionTo(OrderStatus.CANCELLED));
        assertTrue(OrderStatus.PENDING.canTransitionTo(OrderStatus.EXPIRED));
    }

    @Test
    void confirmedOrderCannotBeCancelledAndFinalStatesAreTerminal() {
        assertFalse(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.CANCELLED));
        assertFalse(OrderStatus.SHIPPING.canTransitionTo(OrderStatus.CANCELLED));
        for (OrderStatus terminal : new OrderStatus[] {
                OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.EXPIRED}) {
            for (OrderStatus next : OrderStatus.values()) {
                assertFalse(terminal.canTransitionTo(next));
            }
        }
    }

    @Test
    void totalsAreComputedFromItemsAndShippingFee() {
        CustomerOrder order = newOrder();
        assertEquals(0, new BigDecimal("399000.00").compareTo(order.getSubtotal()));
        assertEquals(0, new BigDecimal("429000.00").compareTo(order.getTotalAmount()));
        assertEquals(2, order.getItems().size());
    }

    @Test
    void transitionRecordsHistoryAndRejectsInvalidMoves() {
        CustomerOrder order = newOrder();
        order.recordCreated(order.getUserId());
        order.transitionTo(OrderStatus.CANCELLED, order.getUserId(), "Doi y");

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals("Doi y", order.getCancelReason());
        assertEquals(2, order.getEvents().size());

        ApiException ex = assertThrows(ApiException.class,
                () -> order.transitionTo(OrderStatus.CONFIRMED, null, null));
        assertEquals("INVALID_ORDER_TRANSITION", ex.code());
    }
}
