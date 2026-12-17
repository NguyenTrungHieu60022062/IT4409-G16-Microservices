
package vn.it4409.g16.product.inventory.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryAdjustmentRequest;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryEventResponse;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryResponse;
import vn.it4409.g16.product.inventory.service.InventoryService;
import vn.it4409.g16.product.web.ProductDtos.PageResponse;

@RestController
@RequestMapping("/api/products/{productId}/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public InventoryResponse getInventory(
            @PathVariable UUID productId
    ) {
        return inventoryService.getInventory(productId);
    }

    @PostMapping("/adjustments")
    public InventoryResponse adjustInventory(
            @PathVariable UUID productId,
            @Valid @RequestBody InventoryAdjustmentRequest request
    ) {
        return inventoryService.adjustInventory(productId, request);
    }

    @GetMapping("/events")
    public PageResponse<InventoryEventResponse> getInventoryEvents(
            @PathVariable UUID productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return inventoryService.getInventoryEvents(productId, page, size);
    }
}
