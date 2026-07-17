package com.baobin.videobrief.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "analysis_job", indexes = {
        @Index(name = "idx_job_owner_created", columnList = "owner_id,created_at"),
        @Index(name = "idx_job_video", columnList = "video_id")
})
public class AnalysisJob {

    public enum State { QUEUED, RUNNING, COMPLETED, FAILED }

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 36)
    private String videoId;

    @Column(nullable = false)
    private Long ownerId;

    @Column(nullable = false, length = 24)
    private String mode;

    @Column(nullable = false, length = 16)
    private String language;

    @Column(nullable = false, length = 16)
    private String detail;

    @Column(nullable = false, length = 1000)
    private String goal;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private State state;

    @Column(nullable = false, length = 32)
    private String stage;

    @Column(nullable = false)
    private int progress;

    @Column(length = 500)
    private String message;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String resultJson;

    @Lob
    @Column(columnDefinition = "TEXT")
    private String resultMarkdown;

    @Column(length = 1000)
    private String errorMessage;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected AnalysisJob() {
    }

    public AnalysisJob(String id, String videoId, Long ownerId, String mode, String language, String detail,
                       String goal, String fingerprint) {
        this.id = id;
        this.videoId = videoId;
        this.ownerId = ownerId;
        this.mode = mode;
        this.language = language;
        this.detail = detail;
        this.goal = goal;
        this.fingerprint = fingerprint;
        this.state = State.QUEUED;
        this.stage = "QUEUED";
        this.progress = 0;
        this.message = "Waiting for an analysis worker";
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public String getId() { return id; }
    public String getVideoId() { return videoId; }
    public Long getOwnerId() { return ownerId; }
    public String getMode() { return mode; }
    public String getLanguage() { return language; }
    public String getDetail() { return detail; }
    public String getGoal() { return goal; }
    public String getFingerprint() { return fingerprint; }
    public State getState() { return state; }
    public String getStage() { return stage; }
    public int getProgress() { return progress; }
    public String getMessage() { return message; }
    public String getResultJson() { return resultJson; }
    public String getResultMarkdown() { return resultMarkdown; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void progress(String stage, int progress, String message) {
        this.state = State.RUNNING;
        this.stage = stage;
        this.progress = Math.max(0, Math.min(progress, 99));
        this.message = message;
        this.updatedAt = Instant.now();
    }

    public void complete(String resultJson, String resultMarkdown) {
        this.state = State.COMPLETED;
        this.stage = "COMPLETED";
        this.progress = 100;
        this.message = "Analysis completed";
        this.resultJson = resultJson;
        this.resultMarkdown = resultMarkdown;
        this.errorMessage = null;
        this.updatedAt = Instant.now();
    }

    public void fail(String errorMessage) {
        this.state = State.FAILED;
        this.stage = "FAILED";
        this.message = "Analysis failed";
        this.errorMessage = errorMessage;
        this.updatedAt = Instant.now();
    }

    public void retry() {
        this.state = State.QUEUED;
        this.stage = "QUEUED";
        this.progress = 0;
        this.message = "Waiting for an analysis worker";
        this.errorMessage = null;
        this.updatedAt = Instant.now();
    }
}

