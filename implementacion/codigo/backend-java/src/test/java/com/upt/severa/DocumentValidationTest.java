package com.upt.severa;

import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.domain.exception.InvalidDocumentException;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
class DocumentValidationTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> tempDir.toString());
        registry.add("app.documents.max-size-bytes", () -> "1024");
    }

    @Autowired
    private ManageDocumentUseCase manageDocumentUseCase;

    @MockitoBean
    private AiProcessingPort aiProcessingPort;

    @Test
    void rnf03_rejectsEmptyFakeExtensionOversizedTruncatedAndJavascriptDocuments() {
        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("vacio.pdf", "Vacío", new byte[0], "admin"));

        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("texto.txt", "Texto", "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII), "admin"));

        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("falso.pdf", "Falso", "NO_ES_PDF".getBytes(StandardCharsets.US_ASCII), "admin"));

        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("truncado.pdf", "Truncado", "%PDF-1.4\n1 0 obj<<>>".getBytes(StandardCharsets.US_ASCII), "admin"));

        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("js.pdf", "JS", "%PDF-1.4\n/Type /Action /S /JavaScript\n%%EOF".getBytes(StandardCharsets.US_ASCII), "admin"));

        byte[] oversized = new byte[2048];
        System.arraycopy("%PDF-1.4".getBytes(StandardCharsets.US_ASCII), 0, oversized, 0, 8);
        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("grande.pdf", "Grande", oversized, "admin"));
    }

    @Test
    void indexesValidPdfAndTransitionsStatus() {
        when(aiProcessingPort.indexDocument(any(), any())).thenReturn(4);
        byte[] validPdf = "%PDF-1.4\n1 0 obj<<>>endobj\n%%EOF".getBytes(StandardCharsets.US_ASCII);

        Document doc = manageDocumentUseCase.uploadAndIndex("manual.pdf", "Manual Técnico", validPdf, "admin");
        assertEquals(DocumentStatus.PROCESADO, doc.getStatus());
        assertEquals(4, doc.getChunkCount());

        Document deleted = manageDocumentUseCase.deleteDocument(doc.getDocumentId(), "admin");
        assertEquals(DocumentStatus.ELIMINADO, deleted.getStatus());
    }

    @Test
    void propagatesInvalidDocumentExceptionWhenAiRejectsScannedPdf() {
        when(aiProcessingPort.indexDocument(any(), any()))
                .thenThrow(new InvalidDocumentException("El PDF no contiene texto extraíble."));
        byte[] validHeaderPdf = "%PDF-1.4\n1 0 obj<< /Type /Catalog /ImageOnly true >>endobj\n%%EOF".getBytes(StandardCharsets.US_ASCII);

        assertThrows(InvalidDocumentException.class, () ->
                manageDocumentUseCase.uploadAndIndex("escaneado.pdf", "Escaneado", validHeaderPdf, "admin"));
    }
}
