package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.domain.exception.AiEngineUnavailableException;
import com.upt.severa.domain.exception.InvalidDocumentException;
import com.upt.severa.domain.exception.UnauthorizedToolException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Manejo centralizado de errores HTTP para APIs REST.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AiEngineUnavailableException.class)
    public ResponseEntity<Map<String, Object>> handleAiUnavailable(AiEngineUnavailableException ex) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "AI_ENGINE_UNAVAILABLE", ex.getMessage());
    }

    @ExceptionHandler(UnauthorizedToolException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthorizedTool(UnauthorizedToolException ex) {
        return build(HttpStatus.FORBIDDEN, "UNAUTHORIZED_MCP_TOOL", ex.getMessage());
    }

    @ExceptionHandler({InvalidDocumentException.class, IllegalArgumentException.class, MethodArgumentNotValidException.class})
    public ResponseEntity<Map<String, Object>> handleBadRequest(Exception ex) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handlePayloadTooLarge(MaxUploadSizeExceededException ex) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "El archivo supera el tamaño máximo permitido (15 MB).");
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(NoSuchElementException ex) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage());
    }

    private static ResponseEntity<Map<String, Object>> build(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "timestamp", Instant.now().toString(),
                "status", status.value(),
                "code", code,
                "message", message == null ? status.getReasonPhrase() : message
        ));
    }
}
