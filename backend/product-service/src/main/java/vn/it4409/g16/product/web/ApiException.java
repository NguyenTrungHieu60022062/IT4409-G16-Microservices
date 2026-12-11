
package vn.it4409.g16.product.web;

import java.util.List;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<String> details;

    public ApiException(
            HttpStatus status,
            String code,
            String message,
            List<String> details
    ) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
        this.details = details == null ? List.of() : List.copyOf(details);
    }

    public static ApiException of(
            HttpStatus status,
            String code,
            String message
    ) {
        return new ApiException(status, code, message, List.of());
    }

    public static ApiException badRequest(
            String code,
            String message,
            List<String> details
    ) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                code,
                message,
                details
        );
    }

    public static ApiException notFound(String code, String message) {
        return of(HttpStatus.NOT_FOUND, code, message);
    }

    public static ApiException conflict(String code, String message) {
        return of(HttpStatus.CONFLICT, code, message);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public List<String> details() {
        return details;
    }
}
