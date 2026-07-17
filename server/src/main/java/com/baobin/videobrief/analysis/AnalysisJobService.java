package com.baobin.videobrief.analysis;

import com.baobin.videobrief.auth.AuthenticatedUser;
import com.baobin.videobrief.video.VideoAsset;
import com.baobin.videobrief.video.VideoAssetRepository;
import com.baobin.videobrief.video.VideoService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

@Service
public class AnalysisJobService {

    private static final Set<String> MODES = Set.of("SUMMARY", "STUDY", "MEETING", "HOW_TO");
    private static final Set<String> DETAILS = Set.of("BRIEF", "STANDARD", "DETAILED");

    private final AnalysisJobRepository jobs;
    private final VideoAssetRepository videos;
    private final VideoService videoService;
    private final ConversationMessageRepository messages;
    private final AnalysisFeedbackRepository feedback;
    private final AnalysisPipeline pipeline;
    private final JobEventHub events;
    private final AnalysisDocumentExporter documentExporter;
    private final AiRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final Executor executor;

    public AnalysisJobService(AnalysisJobRepository jobs,
                              VideoAssetRepository videos,
                              VideoService videoService,
                              ConversationMessageRepository messages,
                              AnalysisFeedbackRepository feedback,
                              AnalysisPipeline pipeline,
                              JobEventHub events,
                              AnalysisDocumentExporter documentExporter,
                              AiRateLimiter rateLimiter,
                              ObjectMapper objectMapper,
                              @Qualifier("analysisExecutor") Executor executor) {
        this.jobs = jobs;
        this.videos = videos;
        this.videoService = videoService;
        this.messages = messages;
        this.feedback = feedback;
        this.pipeline = pipeline;
        this.events = events;
        this.documentExporter = documentExporter;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.executor = executor;
    }

    public JobView create(AuthenticatedUser user, String videoId, CreateAnalysisRequest request) {
        VideoAsset video = videoService.requireOwned(user, videoId);
        if (video.getStatus() != VideoAsset.Status.READY) {
            throw new IllegalStateException("The video is not ready for analysis");
        }
        String mode = enumValue(request.mode(), "SUMMARY", MODES, "mode");
        String detail = enumValue(request.detail(), "STANDARD", DETAILS, "detail");
        String language = clean(request.language(), "English", 40, "language");
        String goal = clean(request.goal(), "Identify the main ideas and support them with timestamps.", 1000, "goal");
        String fingerprint = fingerprint(user.id(), videoId, mode, language, detail, goal);
        var reusable = jobs.findFirstByOwnerIdAndFingerprintAndStateInOrderByCreatedAtDesc(
                user.id(), fingerprint, Set.of(AnalysisJob.State.QUEUED, AnalysisJob.State.RUNNING, AnalysisJob.State.COMPLETED)
        );
        if (reusable.isPresent()) return view(reusable.get());
        rateLimiter.acquire(user.id());
        AnalysisJob job = jobs.save(new AnalysisJob(
                UUID.randomUUID().toString(), videoId, user.id(), mode, language, detail, goal, fingerprint
        ));
        publish(job);
        executor.execute(() -> run(job.getId()));
        return view(job);
    }

    public List<JobView> list(AuthenticatedUser user) {
        return jobs.findAllByOwnerIdOrderByCreatedAtDesc(user.id()).stream().map(this::view).toList();
    }

    public JobView get(AuthenticatedUser user, String id) {
        return view(requireOwned(user, id));
    }

    public SseEmitter subscribe(AuthenticatedUser user, String id) {
        AnalysisJob job = requireOwned(user, id);
        return events.subscribe(job.getId(), view(job));
    }

    public JobView retry(AuthenticatedUser user, String id) {
        AnalysisJob job = requireOwned(user, id);
        if (job.getState() == AnalysisJob.State.RUNNING || job.getState() == AnalysisJob.State.QUEUED) {
            throw new IllegalStateException("The analysis is already running");
        }
        job.retry();
        jobs.save(job);
        publish(job);
        executor.execute(() -> run(job.getId()));
        return view(job);
    }

    public FollowUpView ask(AuthenticatedUser user, String id, String question) {
        AnalysisJob job = requireOwned(user, id);
        if (job.getState() != AnalysisJob.State.COMPLETED) {
            throw new IllegalStateException("Complete the analysis before asking follow-up questions");
        }
        String normalized = clean(question, null, 1000, "question");
        if (normalized == null) throw new IllegalArgumentException("Question cannot be blank");
        AnalysisOutput output = parse(job.getResultJson());
        VideoAsset video = videos.findById(job.getVideoId())
                .orElseThrow(() -> new NoSuchElementException("Video not found"));
        ConversationMessage userMessage = messages.save(new ConversationMessage(
                id, user.id(), ConversationMessage.Role.USER, normalized
        ));
        String answer = pipeline.answer(video, output, normalized);
        ConversationMessage assistantMessage = messages.save(new ConversationMessage(
                id, user.id(), ConversationMessage.Role.ASSISTANT, answer
        ));
        return new FollowUpView(messageView(userMessage), messageView(assistantMessage));
    }

    public List<MessageView> conversation(AuthenticatedUser user, String id) {
        requireOwned(user, id);
        return messages.findAllByJobIdAndOwnerIdOrderByCreatedAt(id, user.id()).stream()
                .map(this::messageView)
                .toList();
    }

    public void feedback(AuthenticatedUser user, String id, int rating, String comment) {
        requireOwned(user, id);
        if (rating != -1 && rating != 1) {
            throw new IllegalArgumentException("Rating must be -1 or 1");
        }
        if (comment != null && comment.length() > 1000) {
            throw new IllegalArgumentException("Feedback comment cannot exceed 1,000 characters");
        }
        AnalysisFeedback entry = feedback.findByJobIdAndOwnerId(id, user.id())
                .orElseGet(() -> new AnalysisFeedback(id, user.id(), rating, comment));
        entry.update(rating, comment);
        feedback.save(entry);
    }

    public String markdown(AuthenticatedUser user, String id) {
        AnalysisJob job = requireOwned(user, id);
        if (job.getResultMarkdown() == null) throw new IllegalStateException("Analysis result is not ready");
        return job.getResultMarkdown();
    }

    public byte[] docx(AuthenticatedUser user, String id) {
        AnalysisJob job = requireOwned(user, id);
        if (job.getResultJson() == null) throw new IllegalStateException("Analysis result is not ready");
        return documentExporter.toDocx(parse(job.getResultJson()));
    }

    public void recoverInterrupted() {
        jobs.findAllByStateIn(Set.of(AnalysisJob.State.QUEUED, AnalysisJob.State.RUNNING)).forEach(job -> {
            if (job.getState() == AnalysisJob.State.RUNNING) {
                job.retry();
                jobs.save(job);
            }
            executor.execute(() -> run(job.getId()));
        });
    }
    private void run(String id) {
        try {
            AnalysisJob job = jobs.findById(id).orElseThrow();
            VideoAsset video = videos.findById(job.getVideoId()).orElseThrow();
            AnalysisPipeline.AnalysisSpec spec = new AnalysisPipeline.AnalysisSpec(
                    job.getMode(), job.getGoal(), job.getLanguage(), job.getDetail()
            );
            AnalysisOutput output = pipeline.analyze(video, spec,
                    (stage, percent, message) -> updateProgress(id, stage, percent, message));
            job = jobs.findById(id).orElseThrow();
            job.complete(objectMapper.writeValueAsString(output), output.toMarkdown());
            jobs.save(job);
            publish(job);
        } catch (Exception exception) {
            jobs.findById(id).ifPresent(job -> {
                job.fail(safeError(exception));
                jobs.save(job);
                publish(job);
            });
        }
    }

    private void updateProgress(String id, String stage, int percent, String message) {
        jobs.findById(id).ifPresent(job -> {
            job.progress(stage, percent, message);
            jobs.save(job);
            publish(job);
        });
    }

    private AnalysisJob requireOwned(AuthenticatedUser user, String id) {
        return jobs.findByIdAndOwnerId(id, user.id())
                .orElseThrow(() -> new NoSuchElementException("Analysis job not found"));
    }

    private void publish(AnalysisJob job) {
        events.publish(job.getId(), view(job));
    }

    private JobView view(AnalysisJob job) {
        AnalysisOutput result = job.getResultJson() == null ? null : parse(job.getResultJson());
        return new JobView(
                job.getId(), job.getVideoId(), job.getMode(), job.getLanguage(), job.getDetail(), job.getGoal(),
                job.getState(), job.getStage(), job.getProgress(), job.getMessage(), result,
                job.getErrorMessage(), job.getCreatedAt(), job.getUpdatedAt()
        );
    }

    private AnalysisOutput parse(String json) {
        try {
            return objectMapper.readValue(json, AnalysisOutput.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored analysis result is invalid", exception);
        }
    }

    private MessageView messageView(ConversationMessage message) {
        return new MessageView(message.getId(), message.getRole(), message.getContent(), message.getCreatedAt());
    }

    private String enumValue(String value, String fallback, Set<String> allowed, String field) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported analysis " + field);
        }
        return normalized;
    }

    private String clean(String value, String fallback, int max, String field) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim();
        if (normalized != null && normalized.length() > max) {
            throw new IllegalArgumentException(field + " cannot exceed " + max + " characters");
        }
        return normalized;
    }

    private String fingerprint(Long ownerId, String videoId, String mode, String language, String detail, String goal) {
        String value = ownerId + "|" + videoId + "|" + mode + "|" + language + "|" + detail + "|" + goal;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
    private String safeError(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message.substring(0, Math.min(1000, message.length()));
    }

    public record CreateAnalysisRequest(String mode, String language, String detail, String goal) {
    }

    public record JobView(
            String id,
            String videoId,
            String mode,
            String language,
            String detail,
            String goal,
            AnalysisJob.State state,
            String stage,
            int progress,
            String message,
            AnalysisOutput result,
            String error,
            java.time.Instant createdAt,
            java.time.Instant updatedAt
    ) {
    }

    public record MessageView(Long id, ConversationMessage.Role role, String content, java.time.Instant createdAt) {
    }

    public record FollowUpView(MessageView question, MessageView answer) {
    }
}

