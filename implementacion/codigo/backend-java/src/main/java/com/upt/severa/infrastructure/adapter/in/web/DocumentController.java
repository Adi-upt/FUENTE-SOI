package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.domain.model.Document;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Controlador REST protegido (ROLE_ADMIN) para gestión documental PDF (CU-02).
 */
@RestController
@RequestMapping("/api/admin/documents")
public class DocumentController {

    private final ManageDocumentUseCase manageDocumentUseCase;

    public DocumentController(ManageDocumentUseCase manageDocumentUseCase) {
        this.manageDocumentUseCase = manageDocumentUseCase;
    }

    @GetMapping
    public List<Document> list() {
        return manageDocumentUseCase.listAll();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Document> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "folder", required = false) String folder,
            Authentication authentication
    ) throws IOException {
        String actor = authentication != null ? authentication.getName() : "admin";
        Document doc = manageDocumentUseCase.uploadAndIndex(
                file.getOriginalFilename(),
                title,
                folder,
                file.getBytes(),
                actor
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(doc);
    }

    @GetMapping("/{documentId}/file")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable String documentId) {
        Document doc = manageDocumentUseCase.findById(documentId)
                .orElseThrow(() -> new NoSuchElementException("Documento no encontrado: " + documentId));
        byte[] bytes = manageDocumentUseCase.loadPdfContent(documentId)
                .orElseThrow(() -> new NoSuchElementException("Archivo PDF no disponible: " + documentId));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.getOriginalName() + "\"")
                .body(bytes);
    }

    @DeleteMapping("/{documentId}")
    public Document delete(@PathVariable String documentId, Authentication authentication) {
        String actor = authentication != null ? authentication.getName() : "admin";
        return manageDocumentUseCase.deleteDocument(documentId, actor);
    }
}
