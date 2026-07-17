package com.baobin.videobrief.analysis;

import com.baobin.videobrief.video.VideoAsset;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "RUN_GEMINI_SMOKE_TEST", matches = "true")
class GeminiPipelineSmokeTest {

    @Test
    void analyzesPublicYouTubeVideoWithRealGemini() {
        String key = System.getenv("GOOGLE_API_KEY");
        assertThat(key).as("GOOGLE_API_KEY").isNotBlank();
        AnalysisCritic critic = new AnalysisCritic();
        HybridEvidenceRetriever retriever = new HybridEvidenceRetriever();
        LocalVideoContextExtractor local = new LocalVideoContextExtractor(
                false, "ffmpeg", "yt-dlp", "tesseract", "eng", Path.of("target", "gemini-smoke").toString()
        );
        GeminiAnalysisPipeline pipeline = new GeminiAnalysisPipeline(
                new ObjectMapper().findAndRegisterModules(), critic, retriever, local, key, "gemini-3.5-flash"
        );
        VideoAsset video = new VideoAsset(
                "gemini-smoke", 1L, "Public interview lesson",
                VideoAsset.SourceType.PUBLIC_URL, VideoAsset.Status.PROCESSING
        );
        video.attachPublicUrl("https://www.youtube.com/watch?v=wc834eYNlfQ");

        AnalysisOutput output = pipeline.analyze(
                video,
                new AnalysisPipeline.AnalysisSpec("SUMMARY", "Identify the central lesson", "English", "BRIEF"),
                (stage, percent, message) -> { }
        );

        assertThat(output.executiveSummary()).isNotBlank();
        assertThat(output.evidence()).isNotEmpty();
        assertThat(output.quality().score()).isGreaterThan(0);
    }
}
