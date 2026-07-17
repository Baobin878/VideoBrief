package com.baobin.videobrief.analysis;

import com.baobin.videobrief.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api")
public class AnalysisController {

    private final AnalysisJobService jobs;

    public AnalysisController(AnalysisJobService jobs) {
        this.jobs = jobs;
    }

    @PostMapping("/videos/{videoId}/analyses")
    AnalysisJobService.JobView create(@AuthenticationPrincipal AuthenticatedUser user,
                                      @PathVariable String videoId,
                                      @RequestBody AnalysisJobService.CreateAnalysisRequest request) {
        return jobs.create(user, videoId, request);
    }

    @GetMapping("/analyses")
    List<AnalysisJobService.JobView> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return jobs.list(user);
    }

    @GetMapping("/analyses/{id}")
    AnalysisJobService.JobView get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        return jobs.get(user, id);
    }

    @GetMapping(path = "/analyses/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        return jobs.subscribe(user, id);
    }

    @PostMapping("/analyses/{id}/retry")
    AnalysisJobService.JobView retry(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        return jobs.retry(user, id);
    }

    @PostMapping("/analyses/{id}/questions")
    AnalysisJobService.FollowUpView ask(@AuthenticationPrincipal AuthenticatedUser user,
                                        @PathVariable String id,
                                        @Valid @RequestBody QuestionRequest request) {
        return jobs.ask(user, id, request.question());
    }

    @GetMapping("/analyses/{id}/questions")
    List<AnalysisJobService.MessageView> conversation(@AuthenticationPrincipal AuthenticatedUser user,
                                                      @PathVariable String id) {
        return jobs.conversation(user, id);
    }

    @PostMapping("/analyses/{id}/feedback")
    ResponseEntity<Void> feedback(@AuthenticationPrincipal AuthenticatedUser user,
                                  @PathVariable String id,
                                  @Valid @RequestBody FeedbackRequest request) {
        jobs.feedback(user, id, request.rating(), request.comment());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/analyses/{id}/export")
    ResponseEntity<byte[]> export(@AuthenticationPrincipal AuthenticatedUser user,
                                  @PathVariable String id,
                                  @RequestParam(defaultValue = "markdown") String format) {
        boolean word = format.equalsIgnoreCase("docx") || format.equalsIgnoreCase("word");
        byte[] body = word ? jobs.docx(user, id) : jobs.markdown(user, id).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(word ? "video-analysis.docx" : "video-analysis.md").build().toString())
                .contentType(word
                        ? MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                        : MediaType.parseMediaType("text/markdown;charset=UTF-8"))
                .body(body);
    }

    public record QuestionRequest(@NotBlank @Size(max = 1000) String question) {
    }

    public record FeedbackRequest(@Min(-1) @Max(1) int rating, @Size(max = 1000) String comment) {
    }
}

