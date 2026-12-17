package vn.it4409.g16.notification.model;

import java.util.List;
import java.util.UUID;

public record NewNotification(String title, String content, NotificationType type, List<UUID> recipientIds) {
}
