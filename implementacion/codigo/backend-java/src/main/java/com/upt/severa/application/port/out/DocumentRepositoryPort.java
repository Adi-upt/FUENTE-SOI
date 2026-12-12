package com.upt.severa.application.port.out;

import com.upt.severa.domain.model.Document;

import java.util.List;
import java.util.Optional;

/**
 * Puerto de salida para persistencia de archivos PDF originales y metadata.json.
 */
public interface DocumentRepositoryPort {
    Document saveNew(Document document, byte[] pdfBytes);

    Document update(Document document);

    List<Document> findAll();

    Optional<Document> findById(String documentId);

    Optional<byte[]> readPdfBytes(String documentId);
}
