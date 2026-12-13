package com.upt.severa.application.port.in;

import com.upt.severa.domain.model.Document;

import java.util.List;
import java.util.Optional;

/**
 * Puerto de entrada para administración segura del ciclo de vida de manuales PDF.
 */
public interface ManageDocumentUseCase {
    default Document uploadAndIndex(String originalName, String title, byte[] pdfBytes, String actor) {
        return uploadAndIndex(originalName, title, Document.DEFAULT_FOLDER, pdfBytes, actor);
    }

    Document uploadAndIndex(String originalName, String title, String folder, byte[] pdfBytes, String actor);

    List<Document> listAll();

    Optional<Document> findById(String documentId);

    Optional<byte[]> loadPdfContent(String documentId);

    Document deleteDocument(String documentId, String actor);
}
