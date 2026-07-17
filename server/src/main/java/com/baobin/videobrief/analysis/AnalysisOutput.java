package com.baobin.videobrief.analysis;

import java.util.List;

public record AnalysisOutput(
        String title,
        String executiveSummary,
        List<String> keyPoints,
        List<Chapter> chapters,
        List<Evidence> evidence,
        List<String> actionItems,
        List<String> suggestedQuestions,
        List<String> executionPlan,
        QualityReport quality
) {
    public AnalysisOutput {
        title = clean(title, "Video Analysis");
        executiveSummary = clean(executiveSummary, "No executive summary was generated.");
        keyPoints = copy(keyPoints);
        chapters = copy(chapters);
        evidence = copy(evidence);
        actionItems = copy(actionItems);
        suggestedQuestions = copy(suggestedQuestions);
        executionPlan = copy(executionPlan);
        quality = quality == null ? new QualityReport(0, false, List.of(), List.of("Quality review pending")) : quality;
    }

    public AnalysisOutput(String title, String executiveSummary, List<String> keyPoints, List<Chapter> chapters,
                          List<Evidence> evidence, List<String> actionItems, List<String> suggestedQuestions) {
        this(title, executiveSummary, keyPoints, chapters, evidence, actionItems, suggestedQuestions, List.of(), null);
    }

    public AnalysisOutput withQuality(QualityReport report) {
        return new AnalysisOutput(title, executiveSummary, keyPoints, chapters, evidence, actionItems, suggestedQuestions, executionPlan, report);
    }

    public String toMarkdown() {
        StringBuilder markdown = new StringBuilder("# ").append(title).append("\n\n");
        markdown.append("## Executive Summary\n\n").append(executiveSummary).append("\n\n");
        appendList(markdown, "Key Points", keyPoints);
        appendList(markdown, "Execution Plan", executionPlan);
        markdown.append("## Chapters\n\n");
        chapters.forEach(chapter -> markdown
                .append("### ").append(timestamp(chapter.startSeconds())).append(" — ")
                .append(chapter.title()).append("\n\n")
                .append(chapter.summary()).append("\n\n"));
        markdown.append("## Evidence\n\n");
        evidence.forEach(item -> markdown
                .append("- **").append(timestamp(item.timestampSeconds())).append(" · ")
                .append(item.source()).append(":** ").append(item.claim()).append('\n'));
        markdown.append('\n');
        appendList(markdown, "Action Items", actionItems);
        appendList(markdown, "Suggested Follow-up Questions", suggestedQuestions);
        markdown.append("## Quality Review\n\n")
                .append("**Score:** ").append(quality.score()).append("/100 — ")
                .append(quality.passed() ? "Passed" : "Needs review").append("\n\n");
        quality.checks().forEach(check -> markdown.append("- ✓ ").append(check).append('\n'));
        quality.warnings().forEach(warning -> markdown.append("- ⚠ ").append(warning).append('\n'));
        return markdown.toString();
    }

    private static void appendList(StringBuilder markdown, String heading, List<String> items) {
        markdown.append("## ").append(heading).append("\n\n");
        items.forEach(item -> markdown.append("- ").append(item).append('\n'));
        markdown.append('\n');
    }

    private static String timestamp(long seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String clean(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    public record QualityReport(int score, boolean passed, List<String> checks, List<String> warnings) {
        public QualityReport {
            score = Math.max(0, Math.min(100, score));
            checks = copy(checks);
            warnings = copy(warnings);
        }
    }

    public record Chapter(long startSeconds, String title, String summary) {
        public Chapter {
            if (startSeconds < 0) throw new IllegalArgumentException("Chapter timestamp cannot be negative");
            title = clean(title, "Untitled chapter");
            summary = clean(summary, "No chapter summary.");
        }
    }

    public record Evidence(long timestampSeconds, String source, String claim) {
        public Evidence {
            if (timestampSeconds < 0) throw new IllegalArgumentException("Evidence timestamp cannot be negative");
            source = clean(source, "TRANSCRIPT");
            claim = clean(claim, "No evidence text.");
        }
    }
}

