package com.baobin.videobrief.analysis;

import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

@Component
public class AnalysisDocumentExporter {

    public byte[] toDocx(AnalysisOutput output) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            title(document, output.title());
            heading(document, "Executive Summary", 1);
            paragraph(document, output.executiveSummary());
            heading(document, "Key Points", 1);
            output.keyPoints().forEach(item -> bullet(document, item));
            heading(document, "Execution Plan", 1);
            output.executionPlan().forEach(item -> bullet(document, item));
            heading(document, "Chapters", 1);
            output.chapters().forEach(chapter -> {
                heading(document, timestamp(chapter.startSeconds()) + " — " + chapter.title(), 2);
                paragraph(document, chapter.summary());
            });
            heading(document, "Evidence", 1);
            output.evidence().forEach(item -> bullet(document,
                    timestamp(item.timestampSeconds()) + " · " + item.source() + " — " + item.claim()));
            heading(document, "Action Items", 1);
            output.actionItems().forEach(item -> bullet(document, item));
            heading(document, "Suggested Follow-up Questions", 1);
            output.suggestedQuestions().forEach(item -> bullet(document, item));
            heading(document, "Quality Review", 1);
            paragraph(document, "Score: " + output.quality().score() + "/100 — "
                    + (output.quality().passed() ? "Passed" : "Needs review"));
            output.quality().checks().forEach(item -> bullet(document, "Passed: " + item));
            output.quality().warnings().forEach(item -> bullet(document, "Review: " + item));
            document.write(bytes);
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create the Word document", exception);
        }
    }

    private void title(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.LEFT);
        paragraph.setSpacingAfter(260);
        XWPFRun run = paragraph.createRun();
        run.setText(text);
        run.setBold(true);
        run.setFontFamily("Aptos Display");
        run.setFontSize(24);
    }

    private void heading(XWPFDocument document, String text, int level) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setStyle("Heading" + level);
        XWPFRun run = paragraph.createRun();
        run.setText(text);
        run.setBold(true);
        run.setColor("176C4E");
        run.setFontFamily("Aptos Display");
        run.setFontSize(level == 1 ? 16 : 13);
    }

    private void paragraph(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setSpacingAfter(180);
        XWPFRun run = paragraph.createRun();
        run.setText(text);
        run.setFontFamily("Aptos");
        run.setFontSize(11);
    }

    private void bullet(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setIndentationLeft(360);
        paragraph.setIndentationHanging(180);
        XWPFRun run = paragraph.createRun();
        run.setText("• " + text);
        run.setFontFamily("Aptos");
        run.setFontSize(11);
    }

    private String timestamp(long seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }
}
