package vn.it4409.g16.shipping.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.it4409.g16.shipping.client.NotificationClient;

/**
 * Sau khi đổi trạng thái đơn giao hàng đã commit, tạo thông báo cho khách với những trạng thái mà đơn hàng
 * không tự báo: sắp giao, giao không thành công, hoàn trả. (Lấy hàng/giao xong làm đơn chuyển
 * SHIPPING/COMPLETED và order-service đã báo.) Lỗi chỉ ghi log.
 */
@Component
public class CustomerNotifier {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotifier.class);

    private final NotificationClient notifications;

    public CustomerNotifier(NotificationClient notifications) {
        this.notifications = notifications;
    }

    record Message(String title, String content) {
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(ShipmentStatusChanged event) {
        Message message = messageFor(event);
        if (!notifications.isEnabled() || event.customerId() == null || message == null) {
            return;
        }
        // Giao lỗi rồi giao lại có thể lặp trạng thái nên mỗi lần đổi là một sự kiện riêng.
        String key = "shipment:" + event.shipmentId() + ":" + event.status() + ":" + UUID.randomUUID();
        try {
            notifications.send(key, event.customerId(), "SHIPPING_UPDATE", message.title(), message.content());
        } catch (RuntimeException e) {
            log.warn("Không tạo được thông báo {} cho đơn giao hàng {}: {}", event.status(), event.trackingCode(), e.getMessage());
        }
    }

    static Message messageFor(ShipmentStatusChanged e) {
        String code = e.trackingCode() == null ? "của bạn" : e.trackingCode();
        String note = e.description() == null || e.description().isBlank() ? "" : " (" + e.description().trim() + ")";
        return switch (e.status()) {
            case OUT_FOR_DELIVERY -> new Message("Đơn hàng sắp được giao",
                    "Đơn giao hàng " + code + " đang được giao đến bạn. Vui lòng để ý điện thoại để nhận hàng.");
            case DELIVERY_FAILED -> new Message("Giao hàng không thành công",
                    "Đơn giao hàng " + code + " chưa giao được" + note + ". Đơn vị vận chuyển sẽ liên hệ để giao lại.");
            case RETURNED -> new Message("Đơn hàng bị hoàn trả",
                    "Đơn giao hàng " + code + " đã được trả về cửa hàng" + note + ". Vui lòng liên hệ G16-Mart nếu cần hỗ trợ.");
            default -> null;
        };
    }
}
