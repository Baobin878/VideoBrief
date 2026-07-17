package com.baobin.videobrief.video;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "video_asset", indexes = @Index(name = "idx_video_owner_created", columnList = "owner_id,created_at"))
public class VideoAsset {

    public enum SourceType { UPLOAD, PUBLIC_URL }
    public enum Status { READY, PROCESSING, FAILED }

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false)
    private Long ownerId;

    @Column(nullable = false, length = 255)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(length = 2048)
    private String sourceUrl;

    @Column(length = 1024)
    private String storagePath;

    @Column(length = 120)
    private String contentType;

    private Long sizeBytes;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected VideoAsset() {
    }

    public VideoAsset(String id, Long ownerId, String title, SourceType sourceType, Status status) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.sourceType = sourceType;
        this.status = status;
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public Long getOwnerId() { return ownerId; }
    public String getTitle() { return title; }
    public SourceType getSourceType() { return sourceType; }
    public Status getStatus() { return status; }
    public String getSourceUrl() { return sourceUrl; }
    public String getStoragePath() { return storagePath; }
    public String getContentType() { return contentType; }
    public Long getSizeBytes() { return sizeBytes; }
    public Instant getCreatedAt() { return createdAt; }

    public void attachUpload(String storagePath, String contentType, long sizeBytes) {
        this.storagePath = storagePath;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.status = Status.READY;
    }

    public void attachPublicUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
        this.status = Status.READY;
    }
}

