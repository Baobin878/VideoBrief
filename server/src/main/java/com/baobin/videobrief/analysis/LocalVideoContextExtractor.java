package com.baobin.videobrief.analysis;

import com.baobin.videobrief.video.VideoAsset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Component
public class LocalVideoContextExtractor {

    private final boolean enabled;
    private final String ffmpeg;
    private final String ytdlp;
    private final String tesseract;
    private final String ocrLanguages;
    private final Path workRoot;

    public LocalVideoContextExtractor(
            @Value("${videobrief.local-context.enabled:false}") boolean enabled,
            @Value("${videobrief.local-context.ffmpeg-path:ffmpeg}") String ffmpeg,
            @Value("${videobrief.local-context.ytdlp-path:yt-dlp}") String ytdlp,
            @Value("${videobrief.local-context.tesseract-path:tesseract}") String tesseract,
            @Value("${videobrief.local-context.ocr-languages:eng}") String ocrLanguages,
            @Value("${videobrief.local-context.work-directory:./data/context-work}") String workDirectory) {
        this.enabled = enabled;
        this.ffmpeg = ffmpeg;
        this.ytdlp = ytdlp;
        this.tesseract = tesseract;
        this.ocrLanguages = ocrLanguages;
        this.workRoot = Path.of(workDirectory).toAbsolutePath().normalize();
    }

    public ContextEvidence extract(VideoAsset video) {
        if (!enabled) return new ContextEvidence("", List.of());
        Path work = workRoot.resolve(video.getId() + "-" + UUID.randomUUID()).normalize();
        if (!work.startsWith(workRoot)) throw new IllegalStateException("Invalid context work path");
        List<String> warnings = new ArrayList<>();
        try {
            Files.createDirectories(work);
            Path source = resolveSource(video, work);
            Path frames = Files.createDirectories(work.resolve("frames"));
            run(List.of(
                    ffmpeg, "-hide_banner", "-loglevel", "error", "-i", source.toString(),
                    "-vf", "fps=1/30", "-frames:v", "240", "-q:v", "3",
                    frames.resolve("frame_%06d.jpg").toString()
            ), work, Duration.ofMinutes(12));
            List<Path> images;
            try (var paths = Files.list(frames)) {
                images = paths.filter(Files::isRegularFile).sorted().toList();
            }
            String ocr = readFrames(images, warnings);
            return new ContextEvidence(ocr, List.copyOf(warnings));
        } catch (Exception exception) {
            warnings.add("Local FFmpeg/OCR enrichment was skipped: " + safeMessage(exception));
            return new ContextEvidence("", List.copyOf(warnings));
        } finally {
            deleteTree(work);
        }
    }

    private Path resolveSource(VideoAsset video, Path work) throws IOException {
        if (video.getStoragePath() != null && !video.getStoragePath().isBlank()) {
            Path source = Path.of(video.getStoragePath()).toAbsolutePath().normalize();
            if (!Files.isRegularFile(source)) throw new IOException("Stored video is unavailable");
            return source;
        }
        if (video.getSourceUrl() == null || video.getSourceUrl().isBlank()) throw new IOException("Video source is unavailable");
        run(List.of(
                ytdlp, "--no-playlist", "--no-progress", "-f", "bestvideo*+bestaudio/best",
                "--merge-output-format", "mp4", "-o", work.resolve("source.%(ext)s").toString(),
                video.getSourceUrl()
        ), work, Duration.ofMinutes(20));
        try (var paths = Files.list(work)) {
            return paths.filter(path -> path.getFileName().toString().startsWith("source."))
                    .findFirst().orElseThrow(() -> new IOException("yt-dlp did not create a video file"));
        }
    }

    private String readFrames(List<Path> frames, List<String> warnings) throws InterruptedException {
        if (frames.isEmpty()) return "";
        try (var executor = Executors.newFixedThreadPool(Math.min(4, frames.size()))) {
            List<Callable<String>> tasks = new ArrayList<>();
            for (int index = 0; index < frames.size(); index++) {
                final int frameIndex = index;
                tasks.add(() -> ocrFrame(frames.get(frameIndex), frameIndex * 30L));
            }
            StringBuilder context = new StringBuilder("Locally extracted visual text:\n");
            var futures = executor.invokeAll(tasks, 10, TimeUnit.MINUTES);
            for (var future : futures) {
                try {
                    if (!future.isCancelled()) context.append(future.get());
                } catch (Exception exception) {
                    warnings.add("One OCR frame could not be read");
                }
                if (context.length() > 24_000) break;
            }
            return context.toString();
        }
    }

    private String ocrFrame(Path frame, long seconds) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(tesseract, frame.toString(), "stdout", "-l", ocrLanguages)
                .redirectErrorStream(true)
                .start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return "";
        }
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ").trim();
        if (process.exitValue() != 0 || text.isBlank()) return "";
        return "[%02d:%02d OCR] %s%n".formatted(seconds / 60, seconds % 60, text);
    }

    private void run(List<String> command, Path directory, Duration timeout) throws IOException {
        Process process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        try {
            if (!process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("Media command timed out");
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.exitValue() != 0) throw new IOException(output.isBlank() ? "Media command failed" : output);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("Media command was interrupted", exception);
        }
    }

    private void deleteTree(Path directory) {
        if (directory == null || !Files.exists(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // The OS can release a just-closed media handle after this request; stale work is safe to remove later.
        }
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) return exception.getClass().getSimpleName();
        return message.substring(0, Math.min(240, message.length()));
    }

    public record ContextEvidence(String promptText, List<String> warnings) {
    }
}
