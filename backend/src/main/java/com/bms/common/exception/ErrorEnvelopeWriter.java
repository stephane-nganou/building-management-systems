package com.bms.common.exception;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the envelope where no controller advice reaches: Spring Security
 * refuses a request before it gets to a controller.
 */
@Component
public class ErrorEnvelopeWriter {

    private final JsonMapper json;

    public ErrorEnvelopeWriter(JsonMapper json) {
        this.json = json;
    }

    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), ErrorEnvelope.of(errorCode));
    }
}
