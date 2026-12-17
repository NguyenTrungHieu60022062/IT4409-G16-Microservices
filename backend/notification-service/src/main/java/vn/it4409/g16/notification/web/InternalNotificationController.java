package vn.it4409.g16.notification.web;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.notification.model.EventNotification;
import vn.it4409.g16.notification.model.NotificationType;
import vn.it4409.g16.notification.service.NotificationService;

/**
 * API nội bộ: order/payment/shipping-service gọi khi có sự kiện để tự tạo thông báo cho khách
 * (header X-Internal-Service-Token, xem SecurityConfig). 201 = tạo mới, 200 = sự kiện đã nhận trước đó.
 */
@RestController
@RequestMapping("/internal/notifications")
public class InternalNotificationController {

    private final NotificationService notifications;

    public InternalNotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    public record EventRequest(@NotBlank @Size(max = 150) String eventKey, @NotNull UUID userId,
                               @NotNull NotificationType type, @NotBlank @Size(max = 255) String title,
                               @NotBlank @Size(max = 2000) String content) {
    }

    @PostMapping
    public ResponseEntity<Map<String, Boolean>> create(@Valid @RequestBody EventRequest request) {
        boolean created = notifications.createFromEvent(new EventNotification(
                request.eventKey(), request.userId(), request.type(), request.title(), request.content()));
        return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).body(Map.of("created", created));
    }
}
