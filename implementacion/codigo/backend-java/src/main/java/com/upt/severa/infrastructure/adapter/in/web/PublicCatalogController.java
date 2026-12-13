package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Catálogo público de documentos oficiales vigentes (solo lectura sobre PDFs procesados).
 */
@RestController
@RequestMapping("/api/public/documents")
public class PublicCatalogController {

    private final ManageDocumentUseCase manageDocumentUseCase;

    public PublicCatalogController(ManageDocumentUseCase manageDocumentUseCase) {
        this.manageDocumentUseCase = manageDocumentUseCase;
    }

    @GetMapping
    public List<Map<String, Object>> listActiveDocuments() {
        return manageDocumentUseCase.listAll().stream()
                .filter(d -> d.getStatus() == DocumentStatus.PROCESADO)
                .map(d -> Map.<String, Object>of(
                        "documentId", d.getDocumentId(),
                        "title", d.getTitle(),
                        "folder", d.getFolder(),
                        "originalName", d.getOriginalName(),
                        "version", d.getVersion(),
                        "status", "vigente"
                ))
                .toList();
    }

    @GetMapping("/{documentId}/file")
    public ResponseEntity<byte[]> viewActivePdf(@PathVariable String documentId) {
        Document doc = manageDocumentUseCase.findById(documentId)
                .filter(d -> d.getStatus() == DocumentStatus.PROCESADO)
                .orElseThrow(() -> new NoSuchElementException("Documento vigente no encontrado: " + documentId));
        byte[] bytes = manageDocumentUseCase.loadPdfContent(documentId)
                .orElseThrow(() -> new NoSuchElementException("Archivo PDF no disponible: " + documentId));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.getOriginalName() + "\"")
                .body(bytes);
    }
}
