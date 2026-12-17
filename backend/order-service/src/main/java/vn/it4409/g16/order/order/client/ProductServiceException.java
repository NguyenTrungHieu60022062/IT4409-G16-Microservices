package vn.it4409.g16.order.order.client;

/** Product Service từ chối yêu cầu (HTTP 4xx) kèm mã lỗi nghiệp vụ của nó. */
public class ProductServiceException extends RuntimeException {

    private final int status;
    private final String code;

    public ProductServiceException(int status, String code, String message) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
