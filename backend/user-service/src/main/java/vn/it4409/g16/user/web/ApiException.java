package vn.it4409.g16.user.web;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import vn.it4409.g16.user.web.UserDtos.ErrorResponse;

/**
 * Ngoại lệ nghiệp vụ và bộ xử lý lỗi toàn cục (trả JSON {code, message, details}, không lộ stack trace).
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<String> details;
    private final Long retryAfterSeconds;

    public ApiException(HttpStatus status, String code, String message, List<String> details, Long retryAfterSeconds) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
        this.details = details == null ? List.of() : List.copyOf(details);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static ApiException of(HttpStatus status, String code, String message) {
        return new ApiException(status, code, message, null, null);
    }

    public static ApiException badRequest(String code, String message, List<String> details) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, details, null);
    }

    public static ApiException unauthorized(String code, String message) {
        return of(HttpStatus.UNAUTHORIZED, code, message);
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
    public List<String> details() { return details; }
    public Long retryAfterSeconds() { return retryAfterSeconds; }

    @RestControllerAdvice
    public static class Handler {
        private static final Logger log = LoggerFactory.getLogger(Handler.class);

        @ExceptionHandler(ApiException.class)
        ResponseEntity<ErrorResponse> api(ApiException e) {
            ResponseEntity.BodyBuilder res = ResponseEntity.status(e.status());
            if (e.retryAfterSeconds() != null) {
                res.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()));
            }
            return res.body(new ErrorResponse(e.code(), e.getMessage(), e.details()));
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException e) {
            List<String> details = e.getBindingResult().getFieldErrors().stream()
                    .map(f -> f.getDefaultMessage())
                    .distinct()
                    .toList();
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("VALIDATION_FAILED", "Dữ liệu không hợp lệ.", details));
        }

        @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
        ResponseEntity<ErrorResponse> unreadable(Exception e) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("MALFORMED_REQUEST", "Dữ liệu gửi lên không đúng định dạng.", List.of()));
        }

        @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
        ResponseEntity<ErrorResponse> mediaType(HttpMediaTypeNotSupportedException e) {
            return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                    .body(new ErrorResponse("UNSUPPORTED_MEDIA_TYPE", "Chỉ chấp nhận application/json.", List.of()));
        }

        @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
        ResponseEntity<ErrorResponse> method(HttpRequestMethodNotSupportedException e) {
            return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                    .body(new ErrorResponse("METHOD_NOT_ALLOWED", "Phương thức không được hỗ trợ.", List.of()));
        }

        @ExceptionHandler(NoResourceFoundException.class)
        ResponseEntity<ErrorResponse> notFound(NoResourceFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("NOT_FOUND", "Không tìm thấy.", List.of()));
        }

        @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
        ResponseEntity<ErrorResponse> forbidden(Exception e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("FORBIDDEN", "Bạn không có quyền thực hiện thao tác này.", List.of()));
        }

        @ExceptionHandler(org.springframework.orm.ObjectOptimisticLockingFailureException.class)
        ResponseEntity<ErrorResponse> conflict(Exception e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorResponse("CONCURRENT_UPDATE", "Dữ liệu vừa được cập nhật ở nơi khác. Vui lòng tải lại.", List.of()));
        }

        @ExceptionHandler(Exception.class)
        ResponseEntity<ErrorResponse> unexpected(Exception e) {
            log.error("Lỗi không mong đợi", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("INTERNAL_ERROR", "Đã có lỗi xảy ra. Vui lòng thử lại sau.", List.of()));
        }
    }
}
