package vn.it4409.g16.order.order.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Định kỳ chuyển các đơn PENDING đã quá hạn giữ hàng sang EXPIRED và trả lại số hàng đã giữ. */
@Component
public class OrderExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpirationJob.class);
    private static final int BATCH_SIZE = 100;

    private final OrderService orderService;

    public OrderExpirationJob(OrderService orderService) {
        this.orderService = orderService;
    }

    @Scheduled(
            fixedDelayString = "${order.expiration-scan-interval-ms:60000}",
            initialDelayString = "${order.expiration-scan-interval-ms:60000}")
    public void expireDueOrders() {
        List<UUID> dueIds;
        try {
            dueIds = orderService.findDueOrderIds(BATCH_SIZE);
        } catch (RuntimeException e) {
            log.warn("Không quét được đơn hết hạn: {}", e.getMessage());
            return;
        }

        int expired = 0;
        for (UUID id : dueIds) {
            try {
                if (orderService.expireIfDue(id)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                // Lỗi tạm thời (ví dụ Product Service down) -> thử lại ở lần quét sau
                log.warn("Không xử lý được đơn hết hạn {}: {}", id, e.getMessage());
            }
        }
        if (expired > 0) {
            log.info("Đã chuyển {} đơn sang EXPIRED", expired);
        }
    }
}
