
package vn.it4409.g16.product.web;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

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
        @JsonProperty("totalPages")
        public int totalPages() {
            return size <= 0 ? 0 : (int) Math.ceil(total / (double) size);
        }
    }
}
