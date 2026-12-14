package vn.it4409.g16.notification.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.notification.model.DeliverySummary;
import vn.it4409.g16.notification.model.NewNotification;
import vn.it4409.g16.notification.model.NotificationItem;
import vn.it4409.g16.notification.model.NotificationType;
import vn.it4409.g16.notification.service.NotificationService;

@RestController
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    public record CreateRequest(@NotBlank @Size(max = 255) String title, @NotBlank String content,
                                @NotNull NotificationType type,
                                @NotEmpty @Size(max = 500) List<@NotNull UUID> recipientIds) {
    }

    @GetMapping("/api/notifications/me")
    public List<NotificationItem> mine(@AuthenticationPrincipal Jwt jwt,
                                       @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notifications.listMine(subject(jwt), unreadOnly);
    }

    @PatchMapping("/api/notifications/me/{recipientId}/read")
    public NotificationItem markRead(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recipientId) {
        return notifications.markRead(subject(jwt), recipientId);
    }

    @PostMapping("/api/admin/notifications")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest request) {
        return notifications.create(subject(jwt),
                new NewNotification(request.title(), request.content(), request.type(), request.recipientIds()));
    }

    @GetMapping("/api/admin/notifications/summary")
    public DeliverySummary summary() {
        return notifications.summary();
    }

    @GetMapping("/api/admin/notifications")
    public List<NotificationItem> allNotifications() {
        return notifications.listAll();
    }

    static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid subject");
        }
    }
}
