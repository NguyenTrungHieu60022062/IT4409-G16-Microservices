package vn.it4409.g16.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.notification.EmbeddedDb;
import vn.it4409.g16.notification.model.DeliverySummary;
import vn.it4409.g16.notification.model.EventNotification;
import vn.it4409.g16.notification.model.NewNotification;
import vn.it4409.g16.notification.model.NotificationItem;
import vn.it4409.g16.notification.model.NotificationType;
import vn.it4409.g16.notification.repository.NotificationRepository;

/** NotificationService + NotificationRepository chạy SQL thật trên PostgreSQL embedded (schema Flyway). */
class NotificationServiceDbTest {

    private final JdbcTemplate jdbc = new JdbcTemplate(EmbeddedDb.dataSource());
    private final NotificationService service = new NotificationService(new NotificationRepository(jdbc));
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private UUID send(String title, UUID... recipients) {
        return service.create(UUID.randomUUID(),
                new NewNotification(" " + title + " ", " nội dung ", NotificationType.SHIPPING_UPDATE, List.of(recipients)));
    }

    @Test
    void createTrimsAndDeduplicatesRecipients() {
        UUID id = send("Đang giao", alice, bob, alice);

        List<NotificationItem> inbox = service.listMine(alice, false);
        assertEquals(1, inbox.size());
        assertEquals(id, inbox.get(0).notificationId());
        assertEquals("Đang giao", inbox.get(0).title());
        assertEquals("nội dung", inbox.get(0).content());
        assertEquals("PENDING", inbox.get(0).deliveryStatus());
        assertEquals(1, service.listMine(bob, false).size());
    }

    @Test
    void markReadOnlyForOwnerAndKeepsFirstReadTime() {
        send("A", alice);
        send("B", alice);
        NotificationItem item = service.listMine(alice, false).get(0);

        assertThrows(ResponseStatusException.class, () -> service.markRead(bob, item.id()));

        NotificationItem read = service.markRead(alice, item.id());
        assertTrue(read.read());
        assertNotNull(read.readAt());
        assertEquals(read.readAt(), service.markRead(alice, item.id()).readAt());

        List<NotificationItem> unread = service.listMine(alice, true);
        assertEquals(1, unread.size());
        assertFalse(unread.get(0).id().equals(item.id()));
    }

    @Test
    void adminListAndSummaryCountRecipients() {
        DeliverySummary before = service.summary();
        send("C", alice, bob);
        DeliverySummary after = service.summary();

        assertEquals(before.total() + 2, after.total());
        assertEquals(before.pending() + 2, after.pending());
        assertTrue(service.listAll().stream().anyMatch(i -> i.userId().equals(bob)));
    }

    @Test
    void eventNotificationIsDeliveredOncePerEventKey() {
        String key = "order:" + UUID.randomUUID() + ":CONFIRMED";
        EventNotification event = new EventNotification(key, alice, NotificationType.ORDER_CONFIRMATION,
                " Đơn đã được xác nhận ", " Đơn ORD1 đang được chuẩn bị. ");

        assertTrue(service.createFromEvent(event));
        assertFalse(service.createFromEvent(event));

        List<NotificationItem> inbox = service.listMine(alice, false);
        assertEquals(1, inbox.size());
        assertEquals("Đơn đã được xác nhận", inbox.get(0).title());
        assertEquals("ORDER_CONFIRMATION", inbox.get(0).type());
        assertEquals("SENT", inbox.get(0).deliveryStatus());
        assertNotNull(inbox.get(0).sentAt());
        assertFalse(inbox.get(0).read());
    }

    @Test
    void newEventTypesAreAccepted() {
        for (NotificationType type : NotificationType.values()) {
            assertTrue(service.createFromEvent(new EventNotification(UUID.randomUUID().toString(), bob, type, "t", "c")));
        }
        assertEquals(NotificationType.values().length, service.listMine(bob, false).size());
    }
}
