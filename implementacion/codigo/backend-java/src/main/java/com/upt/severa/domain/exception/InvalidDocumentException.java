package com.upt.severa.domain.exception;

/**
 * Excepción lanzada cuando un archivo PDF incumple las validaciones de formato, integridad o tamaño.
 */
public class InvalidDocumentException extends RuntimeException {
    public InvalidDocumentException(String message) {
        super(message);
    }
}
