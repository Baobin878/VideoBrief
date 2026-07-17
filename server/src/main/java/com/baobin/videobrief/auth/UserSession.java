package com.baobin.videobrief.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "user_session", indexes = @Index(name = "idx_session_digest", columnList = "token_digest", unique = true))
public class UserSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, unique = true, length = 64)
    private String tokenDigest;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected UserSession() {
    }

    public UserSession(Long userId, String tokenDigest, Instant expiresAt) {
        this.userId = userId;
        this.tokenDigest = tokenDigest;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
    }

    public Long getUserId() {
        return userId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}

