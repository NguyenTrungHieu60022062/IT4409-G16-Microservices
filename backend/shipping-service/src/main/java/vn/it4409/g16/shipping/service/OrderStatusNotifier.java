package vn.it4409.g16.shipping.service;

import java.util.EnumSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.it4409.g16.shipping.client.OrderClient;
import vn.it4409.g16.shipping.model.ShipmentStatus;

/**
 * Sau khi đổi trạng thái đơn giao hàng đã commit, báo sang order-service để đơn tự chuyển SHIPPING/COMPLETED.
 * Lỗi chỉ ghi log: order-service có tác vụ kiểm tra lại chạy định kỳ nên trạng thái sẽ được đồng bộ lại.
 */
@Component
public class OrderStatusNotifier {

    private static final Logger log = LoggerFactory.getLogger(OrderStatusNotifier.class);

    /** Những trạng thái order-service quan tâm. */
    static final Set<ShipmentStatus> RELEVANT = EnumSet.of(
            ShipmentStatus.PICKED_UP, ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERED);

    private final OrderClient orders;

    public OrderStatusNotifier(OrderClient orders) {
        this.orders = orders;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(ShipmentStatusChanged event) {
        if (!orders.isEnabled() || event.orderId() == null || !RELEVANT.contains(event.status())) {
            return;
        }
        try {
            orders.reportShipmentStatus(event.orderId(), event.status().name());
        } catch (RuntimeException e) {
            log.warn("Không báo được trạng thái {} của đơn giao hàng {} cho order-service: {}",
                    event.status(), event.shipmentId(), e.getMessage());
        }
    }
}
