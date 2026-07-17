package com.baobin.videobrief.analysis;

import com.baobin.videobrief.video.VideoAsset;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "videobrief.ai-provider", havingValue = "demo", matchIfMissing = true)
public class DemoAnalysisPipeline implements AnalysisPipeline {

    private final AnalysisCritic critic;
    private final HybridEvidenceRetriever retriever;

    public DemoAnalysisPipeline(AnalysisCritic critic, HybridEvidenceRetriever retriever) {
        this.critic = critic;
        this.retriever = retriever;
    }

    @Override
    public AnalysisOutput analyze(VideoAsset video, AnalysisSpec spec, ProgressSink progress) {
        progress.update("INGEST", 12, "Preparing the video source");
        progress.update("TRANSCRIBE", 32, "Creating a timestamped transcript");
        progress.update("VISUALS", 48, "Extracting visual text and scene evidence");
        progress.update("RETRIEVE", 64, "Selecting evidence relevant to the analysis goal");
        progress.update("PLAN", 74, "Planning the structured response");
        progress.update("EXECUTE", 88, "Generating conclusions and chapters");
        progress.update("CRITIC", 96, "Checking evidence coverage and structure");

        String goal = spec.goal() == null || spec.goal().isBlank()
                ? "Understand the most important ideas"
                : spec.goal().trim();
        String mode = spec.mode() == null || spec.mode().isBlank() ? "SUMMARY" : spec.mode().toUpperCase();
        AnalysisOutput output = new AnalysisOutput(
                video.getTitle() + " — " + readableMode(mode),
                "This deterministic demo result proves the complete job, progress, storage, and rendering workflow. "
                        + "A real media and model provider will replace this adapter without changing the API.",
                List.of(
                        "The requested goal is: " + goal,
                        "The pipeline separates planning, execution, and evidence criticism.",
                        "Every important statement is designed to link back to a source timestamp."
                ),
                List.of(
                        new AnalysisOutput.Chapter(0, "Opening context", "The video introduces its topic and scope."),
                        new AnalysisOutput.Chapter(95, "Main explanation", "The central ideas and supporting examples are developed."),
                        new AnalysisOutput.Chapter(260, "Conclusions", "The video consolidates its most useful takeaways.")
                ),
                List.of(
                        new AnalysisOutput.Evidence(18, "TRANSCRIPT", "The opening defines the purpose of the video."),
                        new AnalysisOutput.Evidence(126, "TRANSCRIPT + OCR", "The main section presents the core explanation."),
                        new AnalysisOutput.Evidence(278, "TRANSCRIPT", "The conclusion summarizes the recommended next step.")
                ),
                List.of("Review the evidence at 02:06", "Turn the key points into a personal checklist"),
                List.of("What assumptions does the speaker make?", "Which conclusion has the strongest evidence?"),
                List.of("Map the user goal", "Retrieve timestamped audio and visual evidence", "Draft the structured document", "Run the critic checks"),
                null
        );
        return critic.review(output, goal);
    }

    @Override
    public String answer(VideoAsset video, AnalysisOutput output, String question) {
        var evidence = retriever.top(output, question, 3);
        String citations = evidence.stream()
                .map(item -> String.format("%02d:%02d — %s", item.timestampSeconds() / 60,
                        item.timestampSeconds() % 60, item.claim()))
                .collect(java.util.stream.Collectors.joining("; "));
        return "The strongest matching evidence for “" + video.getTitle() + "” is: " + citations
                + ". This demo answer shows the local hybrid retrieval fallback for your question: “"
                + question.trim() + "”.";
    }

    private String readableMode(String mode) {
        return switch (mode) {
            case "STUDY" -> "Study Notes";
            case "MEETING" -> "Meeting Minutes";
            case "HOW_TO" -> "How-To Guide";
            default -> "Structured Summary";
        };
    }
}

