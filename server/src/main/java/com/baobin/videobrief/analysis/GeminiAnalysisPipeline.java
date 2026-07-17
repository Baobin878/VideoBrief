package com.baobin.videobrief.analysis;

import com.baobin.videobrief.video.VideoAsset;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.Part;
import com.google.genai.types.UploadFileConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "videobrief.ai-provider", havingValue = "gemini")
public class GeminiAnalysisPipeline implements AnalysisPipeline {

    private final ObjectMapper json;
    private final String apiKey;
    private final String model;
    private final AnalysisCritic critic;
    private final HybridEvidenceRetriever retriever;
    private final LocalVideoContextExtractor localContext;

    public GeminiAnalysisPipeline(ObjectMapper json,
                                  AnalysisCritic critic,
                                  HybridEvidenceRetriever retriever,
                                  LocalVideoContextExtractor localContext,
                                  @Value("${videobrief.gemini-api-key:}") String apiKey,
                                  @Value("${videobrief.gemini-model:gemini-3.5-flash}") String model) {
        this.json = json;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.critic = critic;
        this.retriever = retriever;
        this.localContext = localContext;
    }

    @Override
    public AnalysisOutput analyze(VideoAsset video, AnalysisSpec spec, ProgressSink progress) {
        requireApiKey();
        progress.update("INGEST", 10, "Preparing the multimodal video source");
        try (Client client = Client.builder().apiKey(apiKey).build()) {
            MediaPart source = mediaPart(client, video, progress);
            try {
                LocalVideoContextExtractor.ContextEvidence local = localContext.extract(video);
                progress.update("TRANSCRIBE", 32, "Reading speech, speakers, and timestamps");
                progress.update("VISUALS", 48, "Inspecting scenes, slides, and on-screen text");
                progress.update("RETRIEVE", 63, "Selecting evidence relevant to your goal");
                progress.update("PLAN", 74, "Planning the document structure");

                Content content = Content.fromParts(source.part(), Part.fromText(analysisPrompt(video, spec, local.promptText())));
                GenerateContentConfig config = GenerateContentConfig.builder()
                        .systemInstruction(Content.fromParts(Part.fromText(systemInstruction())))
                        .responseMimeType("application/json")
                        .responseJsonSchema(outputSchema())
                        .temperature(0.2f)
                        .maxOutputTokens(8192)
                        .build();

                progress.update("EXECUTE", 86, "Generating chapters, conclusions, and actions");
                String response = generateWithRetry(client, content, config);
                AnalysisOutput output = parse(response);
                progress.update("CRITIC", 93, "Checking goal, structure, and timestamp evidence");
                validate(output);
                output = critic.review(output, spec.goal());
                if (!output.quality().passed()) {
                    progress.update("RETRIEVE", 95, "Retrieving evidence requested by the critic");
                    String revisionPrompt = analysisPrompt(video, spec, local.promptText())
                            + "\nRevise this draft to address every critic warning. Draft: "
                            + toJson(output);
                    String revised = generateWithRetry(client,
                            Content.fromParts(source.part(), Part.fromText(revisionPrompt)), config);
                    output = critic.review(parse(revised), spec.goal());
                }
                progress.update("CRITIC", 98, "Quality review finished with score " + output.quality().score());
                return output;
            } finally {
                source.deleteFromGemini(client);
            }
        }
    }

    @Override
    public String answer(VideoAsset video, AnalysisOutput output, String question) {
        requireApiKey();
        try (Client client = Client.builder().apiKey(apiKey).build()) {
            MediaPart source = mediaPart(client, video, (stage, percent, message) -> {});
            try {
                String prompt = """
                        Answer the user's follow-up using only evidence visible or audible in the supplied video.
                        Use the existing analysis as a retrieval index, but verify the answer against the video.
                        Include one or more MM:SS timestamps. If the video does not support an answer, say so plainly.

                        Top evidence selected by hybrid retrieval:
                        %s

                        Existing analysis:
                        %s

                        User question: %s
                        """.formatted(json.writeValueAsString(retriever.top(output, question, 5)), json.writeValueAsString(output), question);
                GenerateContentConfig config = GenerateContentConfig.builder()
                        .temperature(0.15f)
                        .maxOutputTokens(1200)
                        .build();
                String answer = generateWithRetry(client, Content.fromParts(source.part(), Part.fromText(prompt)), config)
;
                if (answer == null || answer.isBlank()) throw new IllegalStateException("Gemini returned an empty answer");
                return answer.trim();
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Unable to prepare the follow-up context", exception);
            } finally {
                source.deleteFromGemini(client);
            }
        }
    }

    private MediaPart mediaPart(Client client, VideoAsset video, ProgressSink progress) {
        if (video.getSourceType() == VideoAsset.SourceType.PUBLIC_URL && isYouTube(video.getSourceUrl())) {
            progress.update("INGEST", 18, "Connecting the public YouTube video to Gemini");
            return new MediaPart(Part.fromUri(video.getSourceUrl(), "video/mp4"), null);
        }
        if (video.getStoragePath() == null || video.getStoragePath().isBlank()) {
            throw new IllegalStateException("Gemini currently accepts uploaded files or public YouTube URLs");
        }
        Path path = Path.of(video.getStoragePath()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) throw new IllegalStateException("The stored video file is unavailable");
        progress.update("INGEST", 18, "Uploading the video to Gemini Files");
        UploadFileConfig uploadConfig = UploadFileConfig.builder()
                .displayName(video.getTitle())
                .mimeType(video.getContentType() == null ? "video/mp4" : video.getContentType())
                .build();
        com.google.genai.types.File uploaded = client.files.upload(path.toFile(), uploadConfig);
        uploaded = awaitActive(client, uploaded);
        String uri = uploaded.uri().orElseThrow(() -> new IllegalStateException("Gemini did not return a file URI"));
        String mime = uploaded.mimeType().orElse(video.getContentType() == null ? "video/mp4" : video.getContentType());
        return new MediaPart(Part.fromUri(uri, mime), uploaded.name().orElse(null));
    }

    private com.google.genai.types.File awaitActive(Client client, com.google.genai.types.File file) {
        Instant deadline = Instant.now().plus(Duration.ofMinutes(5));
        com.google.genai.types.File current = file;
        while (Instant.now().isBefore(deadline)) {
            String state = current.state().map(Object::toString).orElse("ACTIVE");
            if (state.equalsIgnoreCase("ACTIVE")) return current;
            if (state.equalsIgnoreCase("FAILED")) throw new IllegalStateException("Gemini could not process the video upload");
            String name = current.name().orElseThrow(() -> new IllegalStateException("Gemini upload has no file name"));
            try {
                Thread.sleep(1500);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Video processing was interrupted", exception);
            }
            current = client.files.get(name, null);
        }
        throw new IllegalStateException("Gemini video processing timed out");
    }

    private String analysisPrompt(VideoAsset video, AnalysisSpec spec, String localEvidence) {
        return """
                Analyze the complete video and create an evidence-backed document in %s.

                Title: %s
                Document mode: %s
                Detail level: %s
                User goal: %s

                Optional local FFmpeg/Tesseract evidence:
                %s

                Requirements:
                1. Use both audio and visuals. Treat slide text and important on-screen text as OCR evidence.
                2. Make timestamps numeric seconds from the beginning of the video.
                3. Separate observed facts from interpretation. Do not invent quotes or claims.
                4. Chapters must cover the whole video in chronological order.
                5. Evidence should support the most important conclusions and label its source TRANSCRIPT, VISUAL, OCR, or a combination.
                6. Adapt action items and suggested questions to the requested mode and goal.
                7. Provide a short executionPlan explaining how the goal was mapped to evidence and conclusions.
                8. Perform an internal critic pass before returning the final JSON. Remove unsupported claims.
                """.formatted(spec.language(), video.getTitle(), spec.mode(), spec.detail(), spec.goal(),
                localEvidence == null || localEvidence.isBlank() ? "No local enrichment configured." : localEvidence);
    }

    private String systemInstruction() {
        return "You are VideoBrief's multimodal research analyst. Produce concise, well-organized, source-grounded video intelligence. Return only schema-valid JSON.";
    }

    private Map<String, Object> outputSchema() {
        Map<String, Object> string = Map.of("type", "string");
        Map<String, Object> integer = Map.of("type", "integer", "minimum", 0);
        Map<String, Object> chapter = Map.of(
                "type", "object",
                "properties", Map.of("startSeconds", integer, "title", string, "summary", string),
                "required", List.of("startSeconds", "title", "summary")
        );
        Map<String, Object> evidence = Map.of(
                "type", "object",
                "properties", Map.of("timestampSeconds", integer, "source", string, "claim", string),
                "required", List.of("timestampSeconds", "source", "claim")
        );
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "title", string,
                        "executiveSummary", string,
                        "keyPoints", Map.of("type", "array", "items", string),
                        "chapters", Map.of("type", "array", "items", chapter),
                        "evidence", Map.of("type", "array", "items", evidence),
                        "actionItems", Map.of("type", "array", "items", string),
                        "suggestedQuestions", Map.of("type", "array", "items", string),
                        "executionPlan", Map.of("type", "array", "items", string)
                ),
                "required", List.of("title", "executiveSummary", "keyPoints", "chapters", "evidence", "actionItems", "suggestedQuestions", "executionPlan")
        );
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize analysis context", exception);
        }
    }

    private String generateWithRetry(Client client, Content content, GenerateContentConfig config) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return client.models.generateContent(model, content, config).text();
            } catch (RuntimeException exception) {
                last = exception;
                String error = exception.getMessage() == null ? "" : exception.getMessage();
                if (error.matches("^4(?!29)\\d\\d.*") || attempt == 3) break;
                try {
                    Thread.sleep((long) Math.pow(2, attempt - 1) * 1_000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Gemini request was interrupted", interrupted);
                }
            }
        }
        throw new IllegalStateException("Gemini request failed after three attempts", last);
    }
    private AnalysisOutput parse(String response) {
        if (response == null || response.isBlank()) throw new IllegalStateException("Gemini returned an empty analysis");
        try {
            return json.readValue(response, AnalysisOutput.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Gemini returned an invalid structured analysis", exception);
        }
    }

    private void validate(AnalysisOutput output) {
        if (output.keyPoints().isEmpty()) throw new IllegalStateException("The analysis contains no key points");
        if (output.chapters().isEmpty()) throw new IllegalStateException("The analysis contains no chapters");
        if (output.evidence().isEmpty()) throw new IllegalStateException("The analysis contains no timestamped evidence");
    }

    private boolean isYouTube(String url) {
        if (url == null) return false;
        String value = url.toLowerCase();
        return value.contains("youtube.com/") || value.contains("youtu.be/");
    }

    private void requireApiKey() {
        if (apiKey.isBlank()) throw new IllegalStateException("Set GOOGLE_API_KEY before using the Gemini provider");
    }

    private record MediaPart(Part part, String remoteName) {
        void deleteFromGemini(Client client) {
            if (remoteName == null) return;
            try {
                client.files.delete(remoteName, null);
            } catch (RuntimeException ignored) {
                // Gemini automatically expires uploaded files; cleanup failure must not discard an analysis.
            }
        }
    }
}
