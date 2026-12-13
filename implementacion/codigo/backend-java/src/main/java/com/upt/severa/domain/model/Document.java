package com.upt.severa.domain.model;

import java.time.Instant;

/**
 * Entidad de dominio que representa un documento PDF técnico y su estado de sincronización.
 */
public class Document {
    public static final String DEFAULT_FOLDER = "Manuales Técnicos";

    private String documentId;
    private String originalName;
    private String title;
    private String folder = DEFAULT_FOLDER;
    private String relativePath;
    private String sha256;
    private long sizeBytes;
    private int version;
    private DocumentStatus status;
    private int chunkCount;
    private Instant uploadedAt;
    private Instant lastIndexedAt;
    private Instant deletedAt;
    private String errorDetail;

    public Document() {
    }

    public Document(
            String documentId,
            String originalName,
            String title,
            String relativePath,
            String sha256,
            long sizeBytes,
            int version,
            DocumentStatus status,
            int chunkCount,
            Instant uploadedAt,
            Instant lastIndexedAt,
            Instant deletedAt,
            String errorDetail
    ) {
        this.documentId = documentId;
        this.originalName = originalName;
        this.title = title;
        this.relativePath = relativePath;
        this.sha256 = sha256;
        this.sizeBytes = sizeBytes;
        this.version = version;
        this.status = status;
        this.chunkCount = chunkCount;
        this.uploadedAt = uploadedAt;
        this.lastIndexedAt = lastIndexedAt;
        this.deletedAt = deletedAt;
        this.errorDetail = errorDetail;
    }

    public boolean isActive() {
        return status == DocumentStatus.PROCESADO;
    }

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
    }

    public String getOriginalName() {
        return originalName;
    }

    public void setOriginalName(String originalName) {
        this.originalName = originalName;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getFolder() {
        return (folder == null || folder.isBlank()) ? DEFAULT_FOLDER : folder;
    }

    public void setFolder(String folder) {
        this.folder = (folder == null || folder.isBlank()) ? DEFAULT_FOLDER : folder.trim();
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }

    public int getChunkCount() {
        return chunkCount;
    }

    public void setChunkCount(int chunkCount) {
        this.chunkCount = chunkCount;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public Instant getLastIndexedAt() {
        return lastIndexedAt;
    }

    public void setLastIndexedAt(Instant lastIndexedAt) {
        this.lastIndexedAt = lastIndexedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getErrorDetail() {
        return errorDetail;
    }

    public void setErrorDetail(String errorDetail) {
        this.errorDetail = errorDetail;
    }
}
