package vn.it4409.g16.notification.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.notification.config.SecurityConfig;
import vn.it4409.g16.notification.model.DeliverySummary;
import vn.it4409.g16.notification.model.NotificationItem;
import vn.it4409.g16.notification.model.NotificationType;
import vn.it4409.g16.notification.service.NotificationService;

@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "notification.jwks-uri=http://localhost:1/jwks.json",
        "notification.issuer=test", "notification.audience=test",
        "notification.allowed-origins=http://localhost:5173"})
class NotificationControllerTest {

    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    @Autowired MockMvc mvc;
    @MockitoBean NotificationService notifications;

    private final UUID user = UUID.randomUUID();

    @Test
    void inboxRequiresLoginAndUsesSubject() throws Exception {
        mvc.perform(get("/api/notifications/me")).andExpect(status().isUnauthorized());

        OffsetDateTime now = OffsetDateTime.now();
        when(notifications.listMine(user, true)).thenReturn(List.of(new NotificationItem(UUID.randomUUID(),
                UUID.randomUUID(), user, "Đơn đã xác nhận", "...", "ORDER_CONFIRMATION", "PENDING", false, now, null, null)));

        mvc.perform(get("/api/notifications/me?unreadOnly=true").with(jwt().jwt(j -> j.subject(user.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Đơn đã xác nhận"))
                .andExpect(jsonPath("$[0].read").value(false));
    }

    @Test
    void markReadOfOthersNotificationIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(notifications.markRead(user, id)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        mvc.perform(patch("/api/notifications/me/" + id + "/read").with(jwt().jwt(j -> j.subject(user.toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void createRequiresAdminAndValidBody() throws Exception {
        String body = "{\"title\":\"Sale\",\"content\":\"Giảm 50%\",\"type\":\"PROMOTION\",\"recipientIds\":[\"" + user + "\"]}";
        mvc.perform(post("/api/admin/notifications").with(jwt()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/notifications").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("[\"" + user + "\"]", "[]")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/notifications").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("PROMOTION", "SPAM")))
                .andExpect(status().isBadRequest());
        verify(notifications, never()).create(any(), any());

        UUID admin = UUID.randomUUID();
        UUID created = UUID.randomUUID();
        when(notifications.create(eq(admin), any())).thenReturn(created);
        mvc.perform(post("/api/admin/notifications").with(jwt().jwt(j -> j.subject(admin.toString())).authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(content().string("\"" + created + "\""));
        verify(notifications).create(eq(admin), argThat(n -> n.type() == NotificationType.PROMOTION
                && n.recipientIds().equals(List.of(user))));
    }

    @Test
    void summaryIsAdminOnly() throws Exception {
        when(notifications.summary()).thenReturn(new DeliverySummary(3, 1, 1, 1));
        mvc.perform(get("/api/admin/notifications/summary").with(jwt())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/notifications/summary").with(jwt().authorities(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
    }
}
