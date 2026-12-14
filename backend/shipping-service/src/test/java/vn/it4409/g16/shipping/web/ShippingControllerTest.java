package vn.it4409.g16.shipping.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.shipping.config.SecurityConfig;
import vn.it4409.g16.shipping.model.ShipmentStatus;
import vn.it4409.g16.shipping.model.Tracking;
import vn.it4409.g16.shipping.service.ShipmentService;

@WebMvcTest(ShippingController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "shipping.jwks-uri=http://localhost:1/jwks.json",
        "shipping.issuer=test", "shipping.audience=test",
        "shipping.allowed-origins=http://localhost:5173"})
class ShippingControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ShipmentService shipments;

    @Test
    void trackingIsPublic() throws Exception {
        when(shipments.track("SP-1")).thenReturn(new Tracking("SP-1", "IN_TRANSIT", List.of()));
        mvc.perform(get("/api/shipping/track/SP-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
    }

    @Test
    void myShipmentsUseTokenSubject() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(get("/api/shipping/me").with(jwt().jwt(j -> j.subject(user.toString()))))
                .andExpect(status().isOk());
        verify(shipments).listMine(user);

        mvc.perform(get("/api/shipping/me").with(jwt().jwt(j -> j.subject("not-a-uuid"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void statusUpdateRequiresAdmin() throws Exception {
        UUID id = UUID.randomUUID();
        String body = "{\"status\":\"DELIVERED\",\"location\":\"Ha Noi\"}";

        mvc.perform(patch("/api/admin/shipments/" + id + "/status").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verify(shipments, never()).updateStatus(any(), any(), any(), any());

        mvc.perform(patch("/api/admin/shipments/" + id + "/status")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        verify(shipments).updateStatus(eq(id), eq(ShipmentStatus.DELIVERED), eq("Ha Noi"), eq(null));
    }

    @Test
    void unknownStatusIsBadRequest() throws Exception {
        mvc.perform(patch("/api/admin/shipments/" + UUID.randomUUID() + "/status")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LOST\"}"))
                .andExpect(status().isBadRequest());
    }
}
