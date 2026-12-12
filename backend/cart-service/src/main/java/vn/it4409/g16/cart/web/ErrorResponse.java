package vn.it4409.g16.cart.web;

import java.util.List;

public record ErrorResponse(
        String code,
        String message,
        List<String> details
) {
    public ErrorResponse {
        details = details == null ? List.of() : List.copyOf(details);
    }
}
