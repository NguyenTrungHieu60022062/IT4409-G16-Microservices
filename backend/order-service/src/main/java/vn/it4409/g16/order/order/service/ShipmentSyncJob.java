package vn.it4409.g16.order.order.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import vn.it4409.g16.order.order.client.ShippingClient;

/**
 * Kiểm tra lại để dự phòng: Shipping Service báo trạng thái đơn giao hàng ngay khi đổi, nhưng nếu lần báo đó
 * lỗi (order-service đang tắt, mạng chập chờn...) thì job này đọc lại đơn giao hàng của các đơn
 * CONFIRMED/SHIPPING và đồng bộ, để đơn không kẹt ở SHIPPING khi hàng đã giao.
 */
@Component
public class ShipmentSyncJob {

    private static final Logger log = LoggerFactory.getLogger(ShipmentSyncJob.class);
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 20;

    private final OrderService orderService;
    private final ShippingClient shipping;

    public ShipmentSyncJob(OrderService orderService, ShippingClient shipping) {
        this.orderService = orderService;
        this.shipping = shipping;
    }

    @Scheduled(
            fixedDelayString = "${order.shipment-sync-interval-ms:300000}",
            initialDelayString = "${order.shipment-sync-interval-ms:300000}")
    public void syncShipments() {
        int synced = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            List<UUID> ids;
            try {
                ids = orderService.findOrdersAwaitingDelivery(page, PAGE_SIZE);
            } catch (RuntimeException e) {
                log.warn("Không quét được đơn đang chờ giao: {}", e.getMessage());
                return;
            }
            for (UUID id : ids) {
                if (syncOne(id)) {
                    synced++;
                }
            }
            if (ids.size() < PAGE_SIZE) {
                break;
            }
        }
        if (synced > 0) {
            log.info("Đã đồng bộ trạng thái đơn giao hàng cho {} đơn", synced);
        }
    }

    /** Trả true nếu đã gửi trạng thái đơn giao hàng vào đơn (không nhất thiết đơn đổi trạng thái). */
    boolean syncOne(UUID orderId) {
        try {
            return shipping.findShipment(orderId)
                    .filter(s -> s.status() != null)
                    .map(s -> {
                        orderService.syncShipmentStatus(orderId, s.status());
                        return true;
                    })
                    .orElse(false);
        } catch (RuntimeException e) {
            // Lỗi tạm thời -> thử lại ở lần quét sau
            log.warn("Không đồng bộ được đơn giao hàng của đơn {}: {}", orderId, e.getMessage());
            return false;
        }
    }
}
