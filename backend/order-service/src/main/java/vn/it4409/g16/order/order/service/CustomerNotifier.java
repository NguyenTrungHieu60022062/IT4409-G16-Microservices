package vn.it4409.g16.order.order.service;

import java.math.BigDecimal;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.it4409.g16.order.order.client.NotificationClient;
import vn.it4409.g16.order.order.entity.PaymentMethod;

/**
 * Tự tạo thông báo cho khách khi đơn được tạo hoặc đổi trạng thái (sau khi transaction commit).
 * Lỗi chỉ ghi log để không ảnh hưởng tới đơn hàng. eventKey = order:{id}:{trạng thái} nên
 * tác vụ kiểm tra lại gọi thêm lần nữa cũng không tạo thông báo trùng.
 */
@Component
public class CustomerNotifier {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotifier.class);

    private final NotificationClient notifications;

    public CustomerNotifier(NotificationClient notifications) {
        this.notifications = notifications;
    }

    /** Message gửi sang notification-service; null = trạng thái này không cần báo. */
    record Message(String type, String title, String content) {
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderChanged(OrderStatusChanged event) {
        if (!notifications.isEnabled() || event.userId() == null) {
            return;
        }
        Message message = messageFor(event);
        if (message == null) {
            return;
        }
        String key = "order:" + event.orderId() + ":" + (event.previous() == null ? "CREATED" : event.status().name());
        try {
            notifications.send(key, event.userId(), message.type(), message.title(), message.content());
        } catch (RuntimeException e) {
            log.warn("Không tạo được thông báo {} cho đơn {}: {}", event.status(), event.orderCode(), e.getMessage());
        }
    }

    static Message messageFor(OrderStatusChanged e) {
        String code = e.orderCode();
        if (e.previous() == null) {
            String content = "Đơn " + code + " trị giá " + money(e.totalAmount()) + " đã được tạo và đang chờ cửa hàng xác nhận.";
            if (e.paymentMethod() != null && e.paymentMethod() != PaymentMethod.COD) {
                content += " Vui lòng hoàn tất thanh toán để đơn được xác nhận.";
            }
            return new Message("ORDER_CONFIRMATION", "Đặt hàng thành công", content);
        }
        return switch (e.status()) {
            case CONFIRMED -> new Message("ORDER_CONFIRMATION", "Đơn hàng đã được xác nhận",
                    "Đơn " + code + " đã được xác nhận và đang được chuẩn bị để giao."
                            + (e.trackingCode() == null ? "" : " Mã giao hàng: " + e.trackingCode() + "."));
            case SHIPPING -> new Message("SHIPPING_UPDATE", "Đơn hàng đang được giao",
                    "Đơn " + code + " đã được bàn giao cho đơn vị vận chuyển."
                            + (e.trackingCode() == null ? "" : " Mã giao hàng: " + e.trackingCode() + "."));
            case COMPLETED -> new Message("ORDER_UPDATE", "Đơn hàng đã hoàn tất",
                    "Đơn " + code + " đã giao thành công. Cảm ơn bạn đã mua sắm tại G16-Mart!");
            case CANCELLED -> new Message("ORDER_UPDATE", "Đơn hàng đã bị hủy",
                    "Đơn " + code + " đã bị hủy" + (e.reason() == null ? "." : ". Lý do: " + e.reason() + "."));
            case EXPIRED -> new Message("ORDER_UPDATE", "Đơn hàng đã hết hạn",
                    "Đơn " + code + " đã quá thời gian giữ hàng nên được hủy tự động.");
            case PENDING -> null;
        };
    }

    /** 230000.00 -> "230.000 ₫". */
    static String money(BigDecimal amount) {
        if (amount == null) {
            return "0 ₫";
        }
        return String.format(Locale.US, "%,.0f", amount).replace(',', '.') + " ₫";
    }
}
