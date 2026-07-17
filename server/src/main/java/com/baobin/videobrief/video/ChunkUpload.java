package com.baobin.videobrief.video;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "chunk_upload", indexes = @Index(name = "idx_upload_owner_created", columnList = "owner_id,created_at"))
public class ChunkUpload {

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false)
    private Long ownerId;

    @Column(nullable = false, length = 180)
    private String filename;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, length = 120)
    private String contentType;

    @Column(nullable = false)
    private long totalBytes;

    @Column(nullable = false)
    private int totalParts;

    @Column(nullable = false)
    private boolean completed;

    @Column(length = 36)
    private String videoId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected ChunkUpload() {
    }

    public ChunkUpload(String id, Long ownerId, String filename, String title, String contentType,
                       long totalBytes, int totalParts) {
        this.id = id;
        this.ownerId = ownerId;
        this.filename = filename;
        this.title = title;
        this.contentType = contentType;
        this.totalBytes = totalBytes;
        this.totalParts = totalParts;
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public Long getOwnerId() { return ownerId; }
    public String getFilename() { return filename; }
    public String getTitle() { return title; }
    public String getContentType() { return contentType; }
    public long getTotalBytes() { return totalBytes; }
    public int getTotalParts() { return totalParts; }
    public boolean isCompleted() { return completed; }
    public String getVideoId() { return videoId; }
    public Instant getCreatedAt() { return createdAt; }

    public void complete(String videoId) {
        this.completed = true;
        this.videoId = videoId;
    }
}
