package vn.it4409.g16.notification.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.notification.config.InternalTokenFilter;
import vn.it4409.g16.notification.config.SecurityConfig;
import vn.it4409.g16.notification.model.NotificationType;
import vn.it4409.g16.notification.service.NotificationService;

@WebMvcTest(InternalNotificationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "notification.jwks-uri=http://localhost:1/jwks.json",
        "notification.issuer=test", "notification.audience=test",
        "notification.allowed-origins=http://localhost:5173",
        "notification.internal-service-token=secret-token"})
class InternalNotificationControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificationService notifications;

    private final UUID user = UUID.randomUUID();

    private String body(String type) {
        return "{\"eventKey\":\"order:1:CONFIRMED\",\"userId\":\"" + user + "\",\"type\":\"" + type
                + "\",\"title\":\"Đơn đã được xác nhận\",\"content\":\"...\"}";
    }

    @Test
    void requiresInternalTokenNotJwt() throws Exception {
        mvc.perform(post("/internal/notifications").contentType(MediaType.APPLICATION_JSON).content(body("ORDER_CONFIRMATION")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/notifications").with(jwt()).header(InternalTokenFilter.HEADER, "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content(body("ORDER_CONFIRMATION")))
                .andExpect(status().isUnauthorized());
        verify(notifications, never()).createFromEvent(any());
    }

    @Test
    void createsOnceAndReportsDuplicates() throws Exception {
        when(notifications.createFromEvent(any())).thenReturn(true, false);
        mvc.perform(post("/internal/notifications").header(InternalTokenFilter.HEADER, "secret-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("ORDER_CONFIRMATION")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(true));
        mvc.perform(post("/internal/notifications").header(InternalTokenFilter.HEADER, "secret-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("ORDER_CONFIRMATION")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false));
        verify(notifications, org.mockito.Mockito.times(2)).createFromEvent(argThat(e ->
                e.userId().equals(user) && e.type() == NotificationType.ORDER_CONFIRMATION));
    }

    @Test
    void rejectsUnknownType() throws Exception {
        mvc.perform(post("/internal/notifications").header(InternalTokenFilter.HEADER, "secret-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("SPAM")))
                .andExpect(status().isBadRequest());
        verify(notifications, never()).createFromEvent(any());
    }
}
