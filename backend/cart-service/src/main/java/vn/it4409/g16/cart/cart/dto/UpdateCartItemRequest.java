package vn.it4409.g16.cart.cart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UpdateCartItemRequest(

        @NotNull
        @Min(1)
        Integer quantity

) {
}
