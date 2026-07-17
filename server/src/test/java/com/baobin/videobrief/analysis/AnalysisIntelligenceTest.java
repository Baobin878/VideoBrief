package com.baobin.videobrief.analysis;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnalysisIntelligenceTest {

    private final AnalysisOutput output = new AnalysisOutput(
            "Tree traversal",
            "The lesson compares traversal strategies and recommends preorder for serialization.",
            List.of("Preorder visits the root first", "Inorder visits the root between subtrees", "Postorder visits the root last"),
            List.of(
                    new AnalysisOutput.Chapter(0, "Definitions", "The three traversals are defined."),
                    new AnalysisOutput.Chapter(90, "Applications", "Serialization is compared.")
            ),
            List.of(
                    new AnalysisOutput.Evidence(15, "TRANSCRIPT", "Preorder begins with the root node."),
                    new AnalysisOutput.Evidence(92, "OCR + VISUAL", "A slide shows root-left-right."),
                    new AnalysisOutput.Evidence(130, "TRANSCRIPT", "The speaker recommends preorder serialization.")
            ),
            List.of("Practice all three traversals"),
            List.of("Why is preorder useful?"),
            List.of("Define the goal", "Compare evidence", "Check timestamps"),
            null
    );

    @Test
    void criticScoresEvidenceAndRetrieverFindsRelevantTimestamp() {
        AnalysisOutput reviewed = new AnalysisCritic().review(output, "Explain preorder serialization");
        List<AnalysisOutput.Evidence> matches = new HybridEvidenceRetriever().top(reviewed, "preorder serialization", 1);

        assertThat(reviewed.quality().score()).isGreaterThanOrEqualTo(80);
        assertThat(matches).singleElement().extracting(AnalysisOutput.Evidence::timestampSeconds).isEqualTo(130L);
    }

    @Test
    void createsReadableWordDocument() throws Exception {
        AnalysisOutput reviewed = new AnalysisCritic().review(output, "Explain preorder serialization");
        byte[] bytes = new AnalysisDocumentExporter().toDocx(reviewed);

        assertThat(bytes).startsWith(new byte[]{'P', 'K'}).hasSizeGreaterThan(1_000);
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            assertThat(document.getParagraphs().stream().map(paragraph -> paragraph.getText()).toList())
                    .contains("Tree traversal", "Executive Summary", "Quality Review");
        }
    }
}
