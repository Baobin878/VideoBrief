package com.baobin.videobrief.video;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Component
public class ChunkStorage {

    private final Path root;

    public ChunkStorage(@Value("${videobrief.upload-directory:./uploads}") String directory) {
        this.root = Path.of(directory).toAbsolutePath().normalize();
    }

    public String safeFilename(String original) {
        String filename = original == null ? "video.mp4" : Path.of(original).getFileName().toString();
        filename = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        return filename.isBlank() || filename.length() > 180 ? "video.mp4" : filename;
    }

    public void store(Long userId, String uploadId, int index, MultipartFile chunk) {
        Path staging = directory(userId, uploadId);
        try {
            Files.createDirectories(staging);
            Files.copy(chunk.getInputStream(), staging.resolve(name(index)), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to store upload part", exception);
        }
    }

    public List<Integer> received(Long userId, String uploadId, int totalParts) {
        Path staging = directory(userId, uploadId);
        List<Integer> result = new ArrayList<>();
        for (int index = 0; index < totalParts; index++) {
            if (Files.isRegularFile(staging.resolve(name(index)))) result.add(index);
        }
        return List.copyOf(result);
    }

    public LocalMediaStorage.StoredMedia assemble(Long userId, String uploadId, String videoId,
                                                   String filename, String contentType, int totalParts) {
        Path outputDirectory = root.resolve(String.valueOf(userId)).resolve(videoId).normalize();
        Path target = outputDirectory.resolve(safeFilename(filename)).normalize();
        if (!target.startsWith(outputDirectory)) throw new IllegalArgumentException("Invalid filename");
        try {
            Files.createDirectories(outputDirectory);
            try (OutputStream output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                for (int index = 0; index < totalParts; index++) {
                    Path part = directory(userId, uploadId).resolve(name(index));
                    if (!Files.isRegularFile(part)) throw new IllegalStateException("Upload part " + index + " is missing");
                    Files.copy(part, output);
                }
            }
            return new LocalMediaStorage.StoredMedia(
                    target.toString(), contentType, Files.size(target), target.getFileName().toString()
            );
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to combine upload parts", exception);
        }
    }

    public void clean(Long userId, String uploadId) {
        Path staging = directory(userId, uploadId);
        if (!Files.exists(staging)) return;
        try (var paths = Files.walk(staging)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to clean upload staging files", exception);
        }
    }

    private Path directory(Long userId, String uploadId) {
        if (uploadId == null || !uploadId.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("Invalid upload id");
        Path staging = root.resolve(String.valueOf(userId)).resolve(".chunks").resolve(uploadId).normalize();
        if (!staging.startsWith(root)) throw new IllegalArgumentException("Invalid upload path");
        return staging;
    }

    private String name(int index) {
        return String.format("%08d.part", index);
    }
}
