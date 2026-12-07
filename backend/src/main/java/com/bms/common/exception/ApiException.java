package com.bms.common.exception;

import java.util.Map;

/**
 * A refusal: the code says what went wrong, and the extras name what it is
 * about, such as the id that was not found. Both reach the client as they
 * are, beside the code's English message.
 *
 * <p>The code doubles as the exception's own message, which is what shows up in
 * a stack trace or a log line.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final transient Map<String, Object> extras;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, Map.of());
    }

    public ApiException(ErrorCode errorCode, Map<String, Object> extras) {
        super(errorCode.code());
        this.errorCode = errorCode;
        this.extras = extras;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public Map<String, Object> extras() {
        return extras;
    }
}
