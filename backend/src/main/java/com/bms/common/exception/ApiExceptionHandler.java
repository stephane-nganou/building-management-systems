package com.bms.common.exception;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Writes every refusal as one envelope (see {@link ErrorEnvelope}). Spring's own
 * answers (405, 400, 404 for an unknown path) keep their status and get the
 * code of that status; only what nothing else handles becomes a 500.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private static final Map<Integer, ErrorCode> BY_STATUS = Map.of(
            400, ErrorCode.BAD_REQUEST,
            404, ErrorCode.NOT_FOUND,
            405, ErrorCode.METHOD_NOT_ALLOWED,
            406, ErrorCode.NOT_ACCEPTABLE,
            413, ErrorCode.PAYLOAD_TOO_LARGE,
            415, ErrorCode.UNSUPPORTED_MEDIA_TYPE,
            503, ErrorCode.SERVICE_UNAVAILABLE);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Object> handleApi(ApiException exception) {
        return answer(exception.errorCode(), exception.extras(), HttpHeaders.EMPTY);
    }

    /** A method security refusal, were one added, answers like the filter chain's. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> handleAccessDenied(AccessDeniedException exception) {
        return answer(ErrorCode.FORBIDDEN, Map.of(), HttpHeaders.EMPTY);
    }

    /**
     * A misconfigured or unreachable Keycloak is our problem, not the caller's,
     * so the reason is logged here and only the code is sent back.
     */
    @ExceptionHandler(IdentityProviderException.class)
    ResponseEntity<Object> handleIdentityProvider(IdentityProviderException exception) {
        log.error("The identity provider could not be used", exception);
        return answer(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE, Map.of(), HttpHeaders.EMPTY);
    }

    /** Anything no code meant to raise: logged with its trace, never echoed. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception exception) {
        log.error("Unexpected failure", exception);
        return answer(ErrorCode.INTERNAL_ERROR, Map.of(), HttpHeaders.EMPTY);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, Object>> fields = exception.getBindingResult().getFieldErrors().stream()
                .map(ApiExceptionHandler::field)
                .toList();
        return answer(ErrorCode.VALIDATION_ERROR, Map.of("fields", fields), headers);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ErrorCode errorCode = BY_STATUS.getOrDefault(status.value(),
                status.is4xxClientError() ? ErrorCode.BAD_REQUEST : ErrorCode.INTERNAL_ERROR);
        return ResponseEntity.status(status).headers(headers).body(ErrorEnvelope.of(errorCode));
    }

    /** HMS's shape, pydantic's: where, what in English, and which rule. */
    private static Map<String, Object> field(FieldError error) {
        return Map.of(
                "loc", List.of("body", error.getField()),
                "msg", String.valueOf(error.getDefaultMessage()),
                "type", String.valueOf(error.getCode()));
    }

    private static ResponseEntity<Object> answer(ErrorCode errorCode, Map<String, ?> extras, HttpHeaders headers) {
        return ResponseEntity.status(errorCode.status()).headers(headers).body(ErrorEnvelope.of(errorCode, extras));
    }
}
