package com.upt.severa.domain.exception;

/**
 * Excepción de dominio lanzada cuando ProjectSevera o la red privada no responden a tiempo.
 */
public class AiEngineUnavailableException extends RuntimeException {
    public AiEngineUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public AiEngineUnavailableException(String message) {
        super(message);
    }
}
