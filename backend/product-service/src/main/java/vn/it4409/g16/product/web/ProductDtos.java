
package vn.it4409.g16.product.web;

import java.util.List;

public final class ProductDtos {

    private ProductDtos() {
    }

    public record ErrorResponse(
            String code,
            String message,
            List<String> details
    ) {
        public ErrorResponse {
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    public record PageResponse<T>(
            List<T> items,
            int page,
            int size,
            long total
    ) {
    }
}
