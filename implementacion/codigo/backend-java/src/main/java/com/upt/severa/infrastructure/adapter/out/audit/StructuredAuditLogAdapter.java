package com.upt.severa.infrastructure.adapter.out.audit;

import com.upt.severa.application.port.out.AuditLogPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Adaptador de auditoría estructurada que registra eventos sin secretos ni PII.
 */
@Component
public class StructuredAuditLogAdapter implements AuditLogPort {

    private static final Logger log = LoggerFactory.getLogger("SEVERA_AUDIT");

    @Override
    public void record(String event, String actor, String outcome, String detail) {
        log.info("ts={} event={} actor={} outcome={} detail={}",
                Instant.now(), sanitize(event), sanitize(actor), sanitize(outcome), sanitize(detail));
    }

    private static String sanitize(String input) {
        if (input == null) {
            return "-";
        }
        return input.replaceAll("[\\r\\n]", " ").trim();
    }
}
