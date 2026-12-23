package vn.it4409.g16.shipping.model;

import java.util.Map;
import java.util.Set;

/**
 * Các trạng thái của đơn giao hàng:
 * WAITING_PICKUP -> PICKED_UP -> IN_TRANSIT -> OUT_FOR_DELIVERY -> DELIVERED
 * Mọi bước trước khi giao xong có thể sang DELIVERY_FAILED hoặc RETURNED; giao lỗi thì giao lại được.
 */
public enum ShipmentStatus {
    WAITING_PICKUP, PICKED_UP, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, DELIVERY_FAILED, RETURNED;

    private static final Map<ShipmentStatus, Set<ShipmentStatus>> NEXT = Map.of(
            WAITING_PICKUP, Set.of(PICKED_UP, DELIVERY_FAILED, RETURNED),
            PICKED_UP, Set.of(IN_TRANSIT, DELIVERY_FAILED, RETURNED),
            IN_TRANSIT, Set.of(OUT_FOR_DELIVERY, DELIVERY_FAILED, RETURNED),
            OUT_FOR_DELIVERY, Set.of(DELIVERED, DELIVERY_FAILED, RETURNED),
            DELIVERY_FAILED, Set.of(OUT_FOR_DELIVERY, RETURNED),
            DELIVERED, Set.of(),
            RETURNED, Set.of());

    public boolean canTransitionTo(ShipmentStatus next) {
        return NEXT.get(this).contains(next);
    }
}
