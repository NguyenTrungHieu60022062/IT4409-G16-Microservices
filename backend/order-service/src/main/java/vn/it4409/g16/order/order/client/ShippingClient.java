package vn.it4409.g16.order.order.client;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.web.ApiException;

/** Gọi API nội bộ /internal/shipments của Shipping Service (header X-Internal-Service-Token). */
@Component
public class ShippingClient {

    private final RestClient restClient;
    private final String internalToken;
    private final String carrier;

    public ShippingClient(RestClient.Builder builder, OrderProperties properties) {
        this.restClient = builder.baseUrl(properties.shippingServiceUrl()).build();
        this.internalToken = properties.internalServiceToken();
        this.carrier = properties.shippingCarrier() == null || properties.shippingCarrier().isBlank()
                ? "G16-Mart Express"
                : properties.shippingCarrier().trim();
    }

    /** Lấy đơn giao hàng hiện có của đơn hoặc tạo mới (WAITING_PICKUP). */
    public ShipmentView ensureShipment(CustomerOrder order) {
        try {
            ShipmentView view = restClient.post()
                    .uri("/internal/shipments")
                    .header(PaymentClient.TOKEN_HEADER, internalToken)
                    .body(new EnsureShipmentRequest(order.getId(), order.getUserId(), carrier,
                            order.getReceiverName(), order.getReceiverPhone(), order.getShippingAddress()))
                    .retrieve()
                    .body(ShipmentView.class);
            if (view == null || view.id() == null || view.trackingCode() == null) {
                throw ApiException.of(HttpStatus.BAD_GATEWAY,
                        "INVALID_SHIPPING_RESPONSE", "Shipping Service trả về dữ liệu không hợp lệ.");
            }
            return view;
        } catch (ResourceAccessException e) {
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE,
                    "SHIPPING_SERVICE_UNAVAILABLE", "Shipping Service tạm thời không hoạt động. Vui lòng thử lại sau.");
        } catch (RestClientException e) {
            throw ApiException.of(HttpStatus.BAD_GATEWAY,
                    "SHIPPING_SERVICE_ERROR", "Không tạo được đơn giao hàng ở Shipping Service.");
        }
    }

    /** Đơn giao hàng mới nhất của đơn; empty nếu Shipping Service chưa có đơn giao hàng nào. */
    public Optional<ShipmentView> findShipment(UUID orderId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/shipments/orders/{orderId}", orderId)
                    .header(PaymentClient.TOKEN_HEADER, internalToken)
                    .retrieve()
                    .body(ShipmentView.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (ResourceAccessException e) {
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE,
                    "SHIPPING_SERVICE_UNAVAILABLE", "Shipping Service tạm thời không hoạt động. Vui lòng thử lại sau.");
        } catch (RestClientException e) {
            throw ApiException.of(HttpStatus.BAD_GATEWAY,
                    "SHIPPING_SERVICE_ERROR", "Không đọc được đơn giao hàng ở Shipping Service.");
        }
    }

    public record EnsureShipmentRequest(UUID orderId, UUID customerId, String carrier,
                                        String receiverName, String receiverPhone, String shippingAddress) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShipmentView(UUID id, String trackingCode, UUID orderId, String status) {
    }
}
