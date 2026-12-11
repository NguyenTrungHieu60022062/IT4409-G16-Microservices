package vn.it4409.g16.product.inventory.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import vn.it4409.g16.product.inventory.service.InventoryReservationService;

@Component
public class InventoryReservationExpirationScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(InventoryReservationExpirationScheduler.class);

    private final InventoryReservationService reservationService;

    public InventoryReservationExpirationScheduler(
            InventoryReservationService reservationService
    ) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelayString = "${product.reservation-expiration-delay-ms:30000}")
    public void expireReservations() {
        int expiredCount = reservationService.expireReservations();

        if (expiredCount > 0) {
            log.info("Expired {} inventory reservation(s)", expiredCount);
        }
    }
}