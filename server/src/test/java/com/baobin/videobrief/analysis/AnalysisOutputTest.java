package com.baobin.videobrief.analysis;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalysisOutputTest {

    @Test
    void rendersEvidenceBackedMarkdown() {
        AnalysisOutput output = new AnalysisOutput(
                "A useful lesson",
                "The speaker explains a repeatable approach.",
                List.of("Start with the problem"),
                List.of(new AnalysisOutput.Chapter(65, "The approach", "A three-part method.")),
                List.of(new AnalysisOutput.Evidence(72, "TRANSCRIPT", "The speaker names all three parts.")),
                List.of("Try the first part"),
                List.of("What is the first part?")
        );

        assertThat(output.toMarkdown())
                .contains("# A useful lesson")
                .contains("01:05 — The approach")
                .contains("01:12 · TRANSCRIPT")
                .contains("## Action Items");
    }

    @Test
    void rejectsNegativeEvidenceTimestamp() {
        assertThatThrownBy(() -> new AnalysisOutput.Evidence(-1, "OCR", "Invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negative");
    }
}
