package com.upt.severa.infrastructure.adapter.out.persistence;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.model.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Adaptador de persistencia en sistema de archivos para PDFs originales y metadata.json atómico.
 */
@Component
public class FileDocumentRepositoryAdapter implements DocumentRepositoryPort {

    private final Path storageRoot;
    private final Path pdfDir;
    private final Path metadataFile;
    private final ObjectMapper objectMapper;
    private final ReentrantLock lock = new ReentrantLock();

    public FileDocumentRepositoryAdapter(
            @Value("${app.storage.dir:./storage}") String storageDir,
            ObjectMapper objectMapper
    ) {
        this.storageRoot = Path.of(storageDir).toAbsolutePath().normalize();
        this.pdfDir = this.storageRoot.resolve("pdfs");
        this.metadataFile = this.storageRoot.resolve("metadata.json");
        this.objectMapper = objectMapper;
        initDirectories();
    }

    private void initDirectories() {
        try {
            Files.createDirectories(pdfDir);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear el directorio de almacenamiento documental", e);
        }
    }

    @Override
    public Document saveNew(Document document, byte[] pdfBytes) {
        lock.lock();
        try {
            Path targetFile = pdfDir.resolve(document.getRelativePath()).normalize();
            if (!targetFile.startsWith(pdfDir)) {
                throw new SecurityException("Ruta de almacenamiento inválida.");
            }
            Files.createDirectories(targetFile.getParent());
            Files.write(targetFile, pdfBytes);

            List<Document> all = readMetadataLocked();
            all.add(document);
            writeMetadataLocked(all);
            return document;
        } catch (IOException e) {
            throw new IllegalStateException("Error al guardar documento PDF y metadatos", e);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Document update(Document document) {
        lock.lock();
        try {
            List<Document> all = readMetadataLocked();
            boolean updated = false;
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).getDocumentId().equals(document.getDocumentId())) {
                    all.set(i, document);
                    updated = true;
                    break;
                }
            }
            if (!updated) {
                all.add(document);
            }
            writeMetadataLocked(all);
            return document;
        } catch (IOException e) {
            throw new IllegalStateException("Error al actualizar metadata.json", e);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<Document> findAll() {
        lock.lock();
        try {
            return readMetadataLocked().stream()
                    .sorted(Comparator.comparing(Document::getUploadedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Optional<Document> findById(String documentId) {
        lock.lock();
        try {
            return readMetadataLocked().stream()
                    .filter(d -> d.getDocumentId().equals(documentId))
                    .findFirst();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Optional<byte[]> readPdfBytes(String documentId) {
        return findById(documentId).flatMap(doc -> {
            Path path = pdfDir.resolve(doc.getRelativePath()).normalize();
            if (!path.startsWith(pdfDir) || !Files.exists(path)) {
                return Optional.empty();
            }
            try {
                return Optional.of(Files.readAllBytes(path));
            } catch (IOException e) {
                return Optional.empty();
            }
        });
    }

    private List<Document> readMetadataLocked() {
        if (!Files.exists(metadataFile)) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(objectMapper.readValue(metadataFile.toFile(), new TypeReference<>() {}));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer metadata.json", e);
        }
    }

    private void writeMetadataLocked(List<Document> documents) throws IOException {
        Files.createDirectories(storageRoot);
        Path tmp = Files.createTempFile(storageRoot, "metadata-", ".tmp.json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), documents);
        try {
            Files.move(tmp, metadataFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(tmp, metadataFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
