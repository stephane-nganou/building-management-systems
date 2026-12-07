package com.bms.common.exception;

import java.util.LinkedHashMap;
import java.util.Map;

/** The one shape of every refusal: {@code {"error": {"code", "message", ...extras}}}. */
public final class ErrorEnvelope {

    private ErrorEnvelope() {
    }

    public static Map<String, Object> of(ErrorCode errorCode) {
        return of(errorCode, Map.of());
    }

    public static Map<String, Object> of(ErrorCode errorCode, Map<String, ?> extras) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", errorCode.code());
        error.put("message", errorCode.message());
        error.putAll(extras);
        return Map.of("error", error);
    }
}
