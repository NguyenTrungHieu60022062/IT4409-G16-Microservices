package vn.it4409.g16.product.inventory.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.product.inventory.dto.InventoryDtos.AvailabilityResponse;
import vn.it4409.g16.product.inventory.service.InventoryService;

/** Endpoint công khai: khách chỉ biết còn bao nhiêu hàng có thể mua. */
@RestController
@RequestMapping("/api/products/{productId}/availability")
public class AvailabilityController {

    private final InventoryService inventoryService;

    public AvailabilityController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public AvailabilityResponse getAvailability(@PathVariable UUID productId) {
        return inventoryService.getAvailability(productId);
    }
}
