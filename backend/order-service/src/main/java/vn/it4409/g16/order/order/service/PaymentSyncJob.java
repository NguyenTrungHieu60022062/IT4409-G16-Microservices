package vn.it4409.g16.order.order.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import vn.it4409.g16.order.order.client.PaymentClient;
import vn.it4409.g16.order.order.client.PaymentClient.PaymentView;

/**
 * Kiểm tra lại để dự phòng: Payment Service báo ngay khi giao dịch SUCCESS, nhưng nếu lần báo đó lỗi
 * (order-service đang tắt, mạng chập chờn...) thì job này đọc lại giao dịch của các đơn thanh toán trước
 * còn PENDING và xác nhận, để đơn đã trả tiền không bị hết hạn giữ hàng.
 * Chu kỳ phải ngắn hơn nhiều so với thời gian giữ hàng (mặc định 15 phút).
 */
@Component
public class PaymentSyncJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentSyncJob.class);
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 20;

    private final OrderService orderService;
    private final PaymentClient payments;

    public PaymentSyncJob(OrderService orderService, PaymentClient payments) {
        this.orderService = orderService;
        this.payments = payments;
    }

    @Scheduled(
            fixedDelayString = "${order.payment-sync-interval-ms:60000}",
            initialDelayString = "${order.payment-sync-interval-ms:60000}")
    public void syncPayments() {
        int synced = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            List<UUID> ids;
            try {
                ids = orderService.findOrdersAwaitingPayment(page, PAGE_SIZE);
            } catch (RuntimeException e) {
                log.warn("Không quét được đơn đang chờ thanh toán: {}", e.getMessage());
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
            log.info("Đã tự xác nhận {} đơn đã thanh toán", synced);
        }
    }

    private boolean syncOne(UUID orderId) {
        try {
            PaymentView payment = payments.findPayment(orderId).orElse(null);
            if (payment == null || !payment.isPaid()) {
                return false;
            }
            orderService.syncPaymentStatus(orderId, payment.status());
            return true;
        } catch (RuntimeException e) {
            // Lỗi tạm thời -> thử lại ở lần quét sau
            log.warn("Không đồng bộ được thanh toán của đơn {}: {}", orderId, e.getMessage());
            return false;
        }
    }
}
