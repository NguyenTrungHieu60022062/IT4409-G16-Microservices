package vn.it4409.g16.shipping.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentStatus;
import vn.it4409.g16.shipping.model.Tracking;
import vn.it4409.g16.shipping.service.ShipmentService;

@RestController
public class ShippingController {

    private final ShipmentService shipments;

    public ShippingController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    public record CreateRequest(@NotNull UUID orderId, @NotNull UUID customerId,
                                @NotBlank @Size(max = 100) String carrier,
                                @NotBlank @Size(max = 150) String receiverName,
                                @NotBlank @Size(max = 30) String receiverPhone,
                                @NotBlank String shippingAddress) {
        NewShipment toNewShipment() {
            return new NewShipment(orderId, customerId, carrier, receiverName, receiverPhone, shippingAddress);
        }
    }

    public record StatusRequest(@NotNull ShipmentStatus status, @Size(max = 255) String location,
                                @Size(max = 2000) String description) {
    }

    @GetMapping("/api/shipping/me")
    public List<Shipment> mine(@AuthenticationPrincipal Jwt jwt) {
        return shipments.listMine(subject(jwt));
    }

    @GetMapping("/api/shipping/me/{id}")
    public Shipment getMine(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return shipments.getMine(subject(jwt), id);
    }

    @GetMapping("/api/shipping/track/{trackingCode}")
    public Tracking track(@PathVariable String trackingCode) {
        return shipments.track(trackingCode);
    }

    @GetMapping("/api/admin/shipments")
    public List<Shipment> allShipments() {
        return shipments.listAll();
    }

    @PostMapping("/api/admin/shipments")
    @ResponseStatus(HttpStatus.CREATED)
    public Shipment create(@Valid @RequestBody CreateRequest request) {
        return shipments.create(request.toNewShipment());
    }

    @PatchMapping("/api/admin/shipments/{id}/status")
    public Shipment updateStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest request) {
        return shipments.updateStatus(id, request.status(), request.location(), request.description());
    }

    static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid subject");
        }
    }
}
