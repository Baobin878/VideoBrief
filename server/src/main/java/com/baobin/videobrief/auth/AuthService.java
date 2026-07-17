package com.baobin.videobrief.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9_]{3,32}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserAccountRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final int sessionDays;

    public AuthService(UserAccountRepository users,
                       UserSessionRepository sessions,
                       PasswordEncoder passwordEncoder,
                       @Value("${videobrief.session-days:7}") int sessionDays) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.sessionDays = sessionDays;
    }

    @Transactional
    public AuthResponse register(String username, String password, String displayName) {
        String normalizedUsername = normalizeUsername(username);
        validatePassword(password);
        if (users.findByUsernameIgnoreCase(normalizedUsername).isPresent()) {
            throw new IllegalStateException("That username is already registered");
        }
        String normalizedDisplayName = displayName == null || displayName.isBlank()
                ? normalizedUsername
                : displayName.trim();
        if (normalizedDisplayName.length() > 80) {
            throw new IllegalArgumentException("Display name cannot exceed 80 characters");
        }
        UserAccount user = users.save(new UserAccount(
                normalizedUsername,
                passwordEncoder.encode(password),
                normalizedDisplayName
        ));
        return createSession(user);
    }

    @Transactional
    public AuthResponse login(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        UserAccount user = users.findByUsernameIgnoreCase(normalizedUsername)
                .orElseThrow(InvalidCredentialsException::new);
        if (!passwordEncoder.matches(password == null ? "" : password, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return createSession(user);
    }

    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return sessions.findByTokenDigest(digest(rawToken))
                .filter(session -> session.getExpiresAt().isAfter(Instant.now()))
                .flatMap(session -> users.findById(session.getUserId()))
                .map(this::view);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            sessions.deleteByTokenDigest(digest(rawToken));
        }
    }

    private AuthResponse createSession(UserAccount user) {
        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Instant expiresAt = Instant.now().plus(sessionDays, ChronoUnit.DAYS);
        sessions.save(new UserSession(user.getId(), digest(token), expiresAt));
        return new AuthResponse(token, expiresAt, view(user));
    }

    private AuthenticatedUser view(UserAccount user) {
        return new AuthenticatedUser(user.getId(), user.getUsername(), user.getDisplayName());
    }

    private String normalizeUsername(String username) {
        String value = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        if (!USERNAME.matcher(value).matches()) {
            throw new IllegalArgumentException("Username must contain 3-32 letters, numbers, or underscores");
        }
        return value;
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("Password must contain 8-128 characters");
        }
    }

    private String digest(String token) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record AuthResponse(String token, Instant expiresAt, AuthenticatedUser user) {
    }
}

