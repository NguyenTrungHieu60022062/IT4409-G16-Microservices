package vn.it4409.g16.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Cổng vào duy nhất của backend: định tuyến /api/** tới 8 service theo tiền tố đường dẫn
 * (cấu hình trong application.yml). /internal/** và các đường dẫn khác không có route -> 404.
 * Gateway không tự xác thực JWT: từng service vẫn tự kiểm tra token như trước.
 */
@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
