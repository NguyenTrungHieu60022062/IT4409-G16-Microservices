package vn.it4409.g16.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Chạy với .env mới copy từ .env.example (chưa điền MAIL_PASSWORD): healthcheck của Docker gọi
 * /actuator/health, nên nó phải trả UP, nếu không mọi service phụ thuộc auth-service đều không khởi động.
 */
@SpringBootTest(properties = {
        "spring.mail.host=127.0.0.1",
        "spring.mail.port=1",
        "spring.mail.username=chua-cau-hinh@gmail.com",
        "spring.mail.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthWithoutSmtpTest {

    @Autowired
    MockMvc mvc;

    @Test
    void healthIsUpWhenSmtpIsNotConfigured() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
