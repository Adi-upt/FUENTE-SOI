package com.upt.severa.application.port.out;

/**
 * Puerto de salida para auditoría estructurada sin exposición de secretos ni PII.
 */
public interface AuditLogPort {
    void record(String event, String actor, String outcome, String detail);
}
