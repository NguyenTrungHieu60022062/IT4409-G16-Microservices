package vn.it4409.g16.notification.model;

import java.util.UUID;

/** Thông báo cho một khách hàng, sinh ra từ một sự kiện; eventKey dùng để chống tạo trùng. */
public record EventNotification(String eventKey, UUID userId, NotificationType type, String title, String content) {
}
