package eu.psapps.nyam.common;

import org.springframework.http.HttpStatus;

/** An error the client is meant to show: {@code code} is a stable key for its i18n strings. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "not_found");
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "forbidden");
    }

    public static ApiException bad(String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, code);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
