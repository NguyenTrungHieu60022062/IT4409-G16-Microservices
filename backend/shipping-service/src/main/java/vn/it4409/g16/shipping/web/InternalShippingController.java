package vn.it4409.g16.shipping.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.*;

import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.service.ShipmentService;
import vn.it4409.g16.shipping.web.ShippingController.CreateRequest;

/**
 * API nội bộ cho order-service (header X-Internal-Service-Token, xem SecurityConfig).
 * Tạo vận đơn theo orderId, idempotent: gọi lại trả về vận đơn đã có.
 */
@RestController
@RequestMapping("/internal/shipments")
public class InternalShippingController {

    private final ShipmentService shipments;

    public InternalShippingController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    @PostMapping
    public Shipment ensure(@Valid @RequestBody CreateRequest request) {
        return shipments.ensureForOrder(request.toNewShipment());
    }

    @GetMapping("/orders/{orderId}")
    public Shipment byOrder(@PathVariable UUID orderId) {
        return shipments.findByOrder(orderId);
    }
}
