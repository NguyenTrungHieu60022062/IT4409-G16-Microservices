package vn.it4409.g16.notification.service;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.notification.model.DeliverySummary;
import vn.it4409.g16.notification.model.NewNotification;
import vn.it4409.g16.notification.model.NotificationItem;
import vn.it4409.g16.notification.repository.NotificationRepository;

@Service
public class NotificationService {

    static final int USER_LIMIT = 200;
    static final int ADMIN_LIMIT = 500;

    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public List<NotificationItem> listMine(UUID userId, boolean unreadOnly) {
        return notifications.findByUser(userId, unreadOnly, USER_LIMIT);
    }

    @Transactional
    public NotificationItem markRead(UUID userId, UUID recipientId) {
        if (notifications.markRead(recipientId, userId) == 0) {
            throw notFound();
        }
        return notifications.findForUser(recipientId, userId).orElseThrow(NotificationService::notFound);
    }

    /** Tạo một thông báo gửi cho nhiều người (bỏ id trùng). Trả id thông báo. */
    @Transactional
    public UUID create(UUID createdBy, NewNotification request) {
        UUID id = UUID.randomUUID();
        notifications.insertNotification(id, request.title().trim(), request.content().trim(), request.type(), createdBy);
        for (UUID userId : request.recipientIds().stream().distinct().toList()) {
            notifications.insertRecipient(id, userId);
        }
        return id;
    }

    @Transactional(readOnly = true)
    public List<NotificationItem> listAll() {
        return notifications.findAll(ADMIN_LIMIT);
    }

    @Transactional(readOnly = true)
    public DeliverySummary summary() {
        return notifications.summary();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
