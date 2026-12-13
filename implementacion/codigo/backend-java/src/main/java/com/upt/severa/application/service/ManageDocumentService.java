package com.upt.severa.application.service;

import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.exception.InvalidDocumentException;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

/**
 * Caso de uso para carga, validación de integridad, indexación y retiro sincronizado de PDFs.
 */
public class ManageDocumentService implements ManageDocumentUseCase {

    private final DocumentRepositoryPort repositoryPort;
    private final AiProcessingPort aiProcessingPort;
    private final AuditLogPort auditLogPort;
    private final long maxSizeBytes;

    public ManageDocumentService(
            DocumentRepositoryPort repositoryPort,
            AiProcessingPort aiProcessingPort,
            AuditLogPort auditLogPort,
            long maxSizeBytes
    ) {
        this.repositoryPort = repositoryPort;
        this.aiProcessingPort = aiProcessingPort;
        this.auditLogPort = auditLogPort;
        this.maxSizeBytes = maxSizeBytes;
    }

    @Override
    public Document uploadAndIndex(String originalName, String title, String folder, byte[] pdfBytes, String actor) {
        validatePdf(originalName, pdfBytes);
        String safeTitle = (title == null || title.isBlank()) ? sanitizeName(originalName) : title.trim();
        String safeFolder = sanitizeFolder(folder);
        String safeOriginalName = sanitizeName(originalName);
        String sha256 = sha256Hex(pdfBytes);

        boolean duplicateExists = repositoryPort.findAll().stream()
                .anyMatch(d -> d.getStatus() != DocumentStatus.ELIMINADO && sha256.equalsIgnoreCase(d.getSha256()));
        if (duplicateExists) {
            throw new InvalidDocumentException("Ya existe un documento activo con la misma huella SHA-256.");
        }

        String documentId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Document pending = new Document(
                documentId,
                safeOriginalName,
                safeTitle,
                documentId + "/v1.pdf",
                sha256,
                pdfBytes.length,
                1,
                DocumentStatus.PENDIENTE,
                0,
                now,
                null,
                null,
                null
        );
        pending.setFolder(safeFolder);

        Document saved = repositoryPort.saveNew(pending, pdfBytes);
        try {
            int chunks = aiProcessingPort.indexDocument(saved, pdfBytes);
            saved.setStatus(DocumentStatus.PROCESADO);
            saved.setChunkCount(chunks);
            saved.setLastIndexedAt(Instant.now());
            saved.setErrorDetail(null);
            Document updated = repositoryPort.update(saved);
            auditLogPort.record("DOCUMENT_INDEX", actor, "SUCCESS", "docId=" + documentId + ",chunks=" + chunks);
            return updated;
        } catch (RuntimeException ex) {
            saved.setStatus(DocumentStatus.ERROR);
            saved.setErrorDetail(ex.getMessage());
            repositoryPort.update(saved);
            auditLogPort.record("DOCUMENT_INDEX", actor, "ERROR", "docId=" + documentId);
            throw ex;
        }
    }

    @Override
    public List<Document> listAll() {
        return repositoryPort.findAll();
    }

    @Override
    public Optional<Document> findById(String documentId) {
        return repositoryPort.findById(documentId);
    }

    @Override
    public Optional<byte[]> loadPdfContent(String documentId) {
        return repositoryPort.findById(documentId)
                .filter(d -> d.getStatus() != DocumentStatus.ELIMINADO)
                .flatMap(d -> repositoryPort.readPdfBytes(d.getDocumentId()));
    }

    @Override
    public Document deleteDocument(String documentId, String actor) {
        Document existing = repositoryPort.findById(documentId)
                .orElseThrow(() -> new NoSuchElementException("Documento no encontrado: " + documentId));

        existing.setStatus(DocumentStatus.ELIMINADO);
        existing.setDeletedAt(Instant.now());
        Document tombstone = repositoryPort.update(existing);

        try {
            aiProcessingPort.deleteDocument(documentId, existing.getVersion());
            auditLogPort.record("DOCUMENT_DELETE", actor, "SUCCESS", "docId=" + documentId);
        } catch (RuntimeException ex) {
            auditLogPort.record("DOCUMENT_DELETE", actor, "PARTIAL_LOCAL_TOMBSTONE", "docId=" + documentId);
        }
        return tombstone;
    }

    private void validatePdf(String originalName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new InvalidDocumentException("El archivo PDF está vacío.");
        }
        if (bytes.length > maxSizeBytes) {
            throw new InvalidDocumentException("El archivo excede el límite máximo permitido de " + maxSizeBytes + " bytes.");
        }
        if (originalName == null || !originalName.toLowerCase().endsWith(".pdf")) {
            throw new InvalidDocumentException("Solo se permiten archivos con extensión .pdf.");
        }
        String header = new String(bytes, 0, Math.min(bytes.length, 16), StandardCharsets.US_ASCII).trim();
        if (!header.startsWith("%PDF-")) {
            throw new InvalidDocumentException("Firma binaria inválida: el archivo no es un PDF legítimo (%PDF-).");
        }
        int tailStart = Math.max(0, bytes.length - 1024);
        String tail = new String(bytes, tailStart, bytes.length - tailStart, StandardCharsets.ISO_8859_1);
        if (!tail.contains("%%EOF")) {
            throw new InvalidDocumentException("El archivo PDF está truncado o corrupto (sin marcador %%EOF).");
        }
        String rawAscii = new String(bytes, StandardCharsets.ISO_8859_1);
        if (rawAscii.contains("/JavaScript") || rawAscii.contains("/JS ") || rawAscii.contains("/JS\n")
                || rawAscii.contains("/JS\r") || rawAscii.contains("/Launch")) {
            throw new InvalidDocumentException("El archivo PDF contiene acciones activas no permitidas (/JavaScript o /Launch).");
        }
    }

    private static String sanitizeFolder(String folder) {
        if (folder == null || folder.isBlank()) {
            return Document.DEFAULT_FOLDER;
        }
        String cleaned = folder.trim().replaceAll("\\s+", " ");
        if (cleaned.length() > 60) {
            cleaned = cleaned.substring(0, 60).trim();
        }
        return cleaned.isEmpty() ? Document.DEFAULT_FOLDER : cleaned;
    }

    private static String sanitizeName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "documento.pdf";
        }
        String base = originalName.replace('\\', '/');
        int idx = base.lastIndexOf('/');
        return (idx >= 0 ? base.substring(idx + 1) : base).replaceAll("[^a-zA-Z0-9._\\- ]", "_");
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible", e);
        }
    }
}
