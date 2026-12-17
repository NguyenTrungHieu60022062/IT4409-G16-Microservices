package vn.it4409.g16.notification.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import vn.it4409.g16.notification.model.DeliverySummary;
import vn.it4409.g16.notification.model.NotificationItem;
import vn.it4409.g16.notification.model.NotificationType;

/** Toàn bộ SQL của bảng notifications / notification_recipients. */
@Repository
public class NotificationRepository {

    private static final String ITEM_SELECT =
            "SELECT r.id,r.notification_id,r.user_id,n.title,n.content,n.type,r.delivery_status,r.is_read,"
                    + "r.created_at,r.sent_at,r.read_at "
                    + "FROM notification_recipients r JOIN notifications n ON n.id=r.notification_id ";

    static final RowMapper<NotificationItem> ITEM = (rs, n) -> new NotificationItem(
            rs.getObject("id", UUID.class), rs.getObject("notification_id", UUID.class),
            rs.getObject("user_id", UUID.class), rs.getString("title"), rs.getString("content"), rs.getString("type"),
            rs.getString("delivery_status"), rs.getBoolean("is_read"), rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("sent_at", OffsetDateTime.class), rs.getObject("read_at", OffsetDateTime.class));

    private final JdbcTemplate db;

    public NotificationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insertNotification(UUID id, String title, String content, NotificationType type, UUID createdBy) {
        db.update("INSERT INTO notifications(id,title,content,type,created_by) VALUES (?,?,?,?,?)",
                id, title, content, type.name(), createdBy);
    }

    /**
     * Thông báo tự động theo sự kiện. Trả false nếu event_key đã có (sự kiện được gửi lại) và không chèn gì.
     */
    public boolean insertEventNotification(UUID id, String eventKey, String title, String content, NotificationType type) {
        return db.update("INSERT INTO notifications(id,title,content,type,event_key) VALUES (?,?,?,?,?) "
                + "ON CONFLICT (event_key) DO NOTHING", id, title, content, type.name(), eventKey) == 1;
    }

    /** Người nhận của thông báo trong ứng dụng: lưu vào hộp thư là đã gửi xong (SENT). */
    public void insertDeliveredRecipient(UUID notificationId, UUID userId) {
        db.update("INSERT INTO notification_recipients(notification_id,user_id,delivery_status,sent_at) "
                + "VALUES (?,?,'SENT',NOW())", notificationId, userId);
    }

    public void insertRecipient(UUID notificationId, UUID userId) {
        db.update("INSERT INTO notification_recipients(notification_id,user_id) VALUES (?,?)", notificationId, userId);
    }

    public List<NotificationItem> findByUser(UUID userId, boolean unreadOnly, int limit) {
        return db.query(ITEM_SELECT + "WHERE r.user_id=? " + (unreadOnly ? "AND r.is_read=FALSE " : "")
                + "ORDER BY r.created_at DESC LIMIT ?", ITEM, userId, limit);
    }

    public Optional<NotificationItem> findForUser(UUID recipientId, UUID userId) {
        return db.query(ITEM_SELECT + "WHERE r.id=? AND r.user_id=?", ITEM, recipientId, userId).stream().findFirst();
    }

    public List<NotificationItem> findAll(int limit) {
        return db.query(ITEM_SELECT + "ORDER BY r.created_at DESC LIMIT ?", ITEM, limit);
    }

    /** Đánh dấu đã đọc (giữ read_at lần đầu). Trả số dòng cập nhật: 0 nếu không phải của người dùng. */
    public int markRead(UUID recipientId, UUID userId) {
        return db.update("UPDATE notification_recipients SET is_read=TRUE, read_at=COALESCE(read_at,NOW()) "
                + "WHERE id=? AND user_id=?", recipientId, userId);
    }

    public DeliverySummary summary() {
        return db.queryForObject("SELECT COUNT(*) total, COUNT(*) FILTER (WHERE delivery_status='SENT') sent, "
                        + "COUNT(*) FILTER (WHERE delivery_status='PENDING') pending, "
                        + "COUNT(*) FILTER (WHERE delivery_status='FAILED') failed FROM notification_recipients",
                (rs, n) -> new DeliverySummary(rs.getLong("total"), rs.getLong("sent"), rs.getLong("pending"), rs.getLong("failed")));
    }
}
