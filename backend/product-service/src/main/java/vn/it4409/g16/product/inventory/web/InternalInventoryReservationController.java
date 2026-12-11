
package vn.it4409.g16.product.inventory.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationRequest;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationResponse;
import vn.it4409.g16.product.inventory.service.InventoryReservationService;

@RestController
@RequestMapping("/internal/inventory/reservations")
public class InternalInventoryReservationController {

    private final InventoryReservationService reservationService;

    public InternalInventoryReservationController(
            InventoryReservationService reservationService
    ) {
        this.reservationService = reservationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(
            @Valid @RequestBody ReservationRequest request
    ) {
        return reservationService.createReservation(request);
    }

    @PostMapping("/{reservationId}/confirm")
    public ReservationResponse confirmReservation(
            @PathVariable UUID reservationId
    ) {
        return reservationService.confirmReservation(reservationId);
    }

    @PostMapping("/{reservationId}/release")
    public ReservationResponse releaseReservation(
            @PathVariable UUID reservationId
    ) {
        return reservationService.releaseReservation(reservationId);
    }
}
