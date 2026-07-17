package com.baobin.videobrief.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "analysis_feedback", indexes = @Index(name = "idx_feedback_job_owner", columnList = "job_id,owner_id", unique = true))
public class AnalysisFeedback {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 36)
    private String jobId;

    @Column(nullable = false)
    private Long ownerId;

    @Column(nullable = false)
    private int rating;

    @Column(length = 1000)
    private String comment;

    @Column(nullable = false)
    private Instant updatedAt;

    protected AnalysisFeedback() {
    }

    public AnalysisFeedback(String jobId, Long ownerId, int rating, String comment) {
        this.jobId = jobId;
        this.ownerId = ownerId;
        update(rating, comment);
    }

    public void update(int rating, String comment) {
        this.rating = rating;
        this.comment = comment == null ? null : comment.trim();
        this.updatedAt = Instant.now();
    }
}

