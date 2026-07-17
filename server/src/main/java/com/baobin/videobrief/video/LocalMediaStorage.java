package com.baobin.videobrief.video;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

@Component
public class LocalMediaStorage {

    private final Path root;

    public LocalMediaStorage(@Value("${videobrief.upload-directory:./uploads}") String directory) {
        this.root = Path.of(directory).toAbsolutePath().normalize();
    }

    public StoredMedia store(Long userId, String videoId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Select a non-empty video file");
        }
        String contentType = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
        if (!contentType.toLowerCase(Locale.ROOT).startsWith("video/")) {
            throw new IllegalArgumentException("Only video files are accepted");
        }
        String filename = safeFilename(file.getOriginalFilename());
        Path directory = root.resolve(String.valueOf(userId)).resolve(videoId).normalize();
        Path target = directory.resolve(filename).normalize();
        if (!target.startsWith(directory)) {
            throw new IllegalArgumentException("Invalid filename");
        }
        try {
            Files.createDirectories(directory);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return new StoredMedia(target.toString(), contentType, file.getSize(), filename);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to store the uploaded video", exception);
        }
    }

    public Resource load(String storagePath) {
        Path path = Path.of(storagePath).toAbsolutePath().normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Stored video file is unavailable");
        }
        return new FileSystemResource(path);
    }

    public void delete(String storagePath) {
        if (storagePath == null || storagePath.isBlank()) return;
        Path path = Path.of(storagePath).toAbsolutePath().normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid storage path");
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to delete the stored video", exception);
        }
    }

    private String safeFilename(String original) {
        String filename = original == null ? "video.mp4" : Path.of(original).getFileName().toString();
        filename = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (filename.isBlank() || filename.length() > 180) {
            return "video.mp4";
        }
        return filename;
    }

    public record StoredMedia(String storagePath, String contentType, long sizeBytes, String filename) {
    }
}

