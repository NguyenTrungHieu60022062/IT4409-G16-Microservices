package vn.it4409.g16.notification.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Một thông báo trong hộp thư của một người nhận (id = id dòng notification_recipients). */
public record NotificationItem(UUID id, UUID notificationId, UUID userId, String title, String content, String type,
                               String deliveryStatus, boolean read, OffsetDateTime createdAt,
                               OffsetDateTime sentAt, OffsetDateTime readAt) {
}
