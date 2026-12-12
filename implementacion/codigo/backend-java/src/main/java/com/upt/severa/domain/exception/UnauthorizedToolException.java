package com.upt.severa.domain.exception;

/**
 * Excepción lanzada cuando se intenta invocar una herramienta MCP o parámetro no autorizado.
 */
public class UnauthorizedToolException extends RuntimeException {
    public UnauthorizedToolException(String message) {
        super(message);
    }
}
