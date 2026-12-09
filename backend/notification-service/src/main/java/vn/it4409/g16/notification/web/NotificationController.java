package vn.it4409.g16.notification.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class NotificationController {
    private final JdbcTemplate db;
    public NotificationController(JdbcTemplate db) { this.db = db; }

    public record CreateRequest(@NotBlank @Size(max=255) String title, @NotBlank String content,
            @NotNull Type type, @NotEmpty @Size(max=500) List<UUID> recipientIds) {}
    public enum Type { ORDER_CONFIRMATION, PAYMENT_SUCCESS, SHIPPING_UPDATE, PROMOTION }
    public record Item(UUID id, UUID notificationId, UUID userId, String title, String content, String type,
            String deliveryStatus, boolean read, OffsetDateTime createdAt, OffsetDateTime sentAt, OffsetDateTime readAt) {}
    public record Summary(long total, long sent, long pending, long failed) {}

    @GetMapping("/api/notifications/me")
    public List<Item> mine(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue="false") boolean unreadOnly) {
        UUID user = subject(jwt);
        String sql = "SELECT r.id,r.notification_id,r.user_id,n.title,n.content,n.type,r.delivery_status,r.is_read,r.created_at,r.sent_at,r.read_at " +
                "FROM notification_recipients r JOIN notifications n ON n.id=r.notification_id WHERE r.user_id=? " +
                (unreadOnly ? "AND r.is_read=FALSE " : "") + "ORDER BY r.created_at DESC LIMIT 200";
        return db.query(sql, (rs, n) -> new Item(rs.getObject("id", UUID.class), rs.getObject("notification_id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("title"), rs.getString("content"), rs.getString("type"),
                rs.getString("delivery_status"), rs.getBoolean("is_read"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("sent_at", OffsetDateTime.class), rs.getObject("read_at", OffsetDateTime.class)), user);
    }

    @PatchMapping("/api/notifications/me/{recipientId}/read")
    public Item markRead(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recipientId) {
        int updated = db.update("UPDATE notification_recipients SET is_read=TRUE, read_at=COALESCE(read_at,NOW()) WHERE id=? AND user_id=?", recipientId, subject(jwt));
        if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return db.query("SELECT r.id,r.notification_id,r.user_id,n.title,n.content,n.type,r.delivery_status,r.is_read,r.created_at,r.sent_at,r.read_at " +
                "FROM notification_recipients r JOIN notifications n ON n.id=r.notification_id WHERE r.id=? AND r.user_id=?",
                (rs,n) -> new Item(rs.getObject("id",UUID.class),rs.getObject("notification_id",UUID.class),rs.getObject("user_id",UUID.class),
                        rs.getString("title"),rs.getString("content"),rs.getString("type"),rs.getString("delivery_status"),rs.getBoolean("is_read"),
                        rs.getObject("created_at",OffsetDateTime.class),rs.getObject("sent_at",OffsetDateTime.class),rs.getObject("read_at",OffsetDateTime.class)),
                recipientId, subject(jwt)).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping("/api/admin/notifications")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public UUID create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest request) {
        UUID id = UUID.randomUUID();
        db.update("INSERT INTO notifications(id,title,content,type,created_by) VALUES (?,?,?,?,?)", id, request.title().trim(), request.content().trim(), request.type().name(), subject(jwt));
        for (UUID userId : request.recipientIds().stream().distinct().toList())
            db.update("INSERT INTO notification_recipients(notification_id,user_id) VALUES (?,?)", id, userId);
        return id;
    }

    @GetMapping("/api/admin/notifications/summary")
    public Summary summary() {
        return db.queryForObject("SELECT COUNT(*) total, COUNT(*) FILTER (WHERE delivery_status='SENT') sent, COUNT(*) FILTER (WHERE delivery_status='PENDING') pending, COUNT(*) FILTER (WHERE delivery_status='FAILED') failed FROM notification_recipients", (rs,n) -> new Summary(rs.getLong("total"),rs.getLong("sent"),rs.getLong("pending"),rs.getLong("failed")));
    }
    @GetMapping("/api/admin/notifications")
    public List<Item> allNotifications() {
        return db.query("SELECT r.id,r.notification_id,r.user_id,n.title,n.content,n.type,r.delivery_status,r.is_read,r.created_at,r.sent_at,r.read_at " +
                "FROM notification_recipients r JOIN notifications n ON n.id=r.notification_id ORDER BY r.created_at DESC LIMIT 500",
                (rs,n) -> new Item(rs.getObject("id",UUID.class),rs.getObject("notification_id",UUID.class),rs.getObject("user_id",UUID.class),
                        rs.getString("title"),rs.getString("content"),rs.getString("type"),rs.getString("delivery_status"),rs.getBoolean("is_read"),
                        rs.getObject("created_at",OffsetDateTime.class),rs.getObject("sent_at",OffsetDateTime.class),rs.getObject("read_at",OffsetDateTime.class)));
    }
    private static UUID subject(Jwt jwt) {
        try { return UUID.fromString(jwt.getSubject()); } catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid subject"); }
    }
}
