package com.baobin.videobrief.analysis;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class AnalysisCritic {

    public AnalysisOutput review(AnalysisOutput output, String goal) {
        int score = 20;
        List<String> checks = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (!output.executiveSummary().isBlank()) {
            score += 15;
            checks.add("Executive summary is present");
        }
        if (output.keyPoints().size() >= 3) {
            score += 15;
            checks.add("At least three key points are covered");
        } else warnings.add("Add more key points");

        if (output.chapters().size() >= 2 && chronological(output.chapters())) {
            score += 15;
            checks.add("Chapters are chronological");
        } else warnings.add("Improve chronological chapter coverage");

        if (output.evidence().size() >= Math.min(3, output.keyPoints().size())) {
            score += 20;
            checks.add("Important conclusions have timestamped evidence");
        } else warnings.add("Add timestamped evidence for more conclusions");

        if (hasSourceDiversity(output.evidence())) {
            score += 5;
            checks.add("Audio and visual evidence are represented");
        } else warnings.add("Visual evidence may be underrepresented");

        if (goalCoverage(output, goal)) {
            score += 10;
            checks.add("The requested goal is reflected in the result");
        } else warnings.add("The result may not fully address the requested goal");

        score = Math.min(100, score);
        return output.withQuality(new AnalysisOutput.QualityReport(score, score >= 80, checks, warnings));
    }

    private boolean chronological(List<AnalysisOutput.Chapter> chapters) {
        long previous = -1;
        for (AnalysisOutput.Chapter chapter : chapters) {
            if (chapter.startSeconds() < previous) return false;
            previous = chapter.startSeconds();
        }
        return true;
    }

    private boolean hasSourceDiversity(List<AnalysisOutput.Evidence> evidence) {
        boolean audio = evidence.stream().anyMatch(item -> item.source().toUpperCase(Locale.ROOT).contains("TRANSCRIPT"));
        boolean visual = evidence.stream().anyMatch(item -> {
            String source = item.source().toUpperCase(Locale.ROOT);
            return source.contains("VISUAL") || source.contains("OCR");
        });
        return audio && visual;
    }

    private boolean goalCoverage(AnalysisOutput output, String goal) {
        Set<String> goalWords = words(goal);
        if (goalWords.isEmpty()) return true;
        String document = output.title() + " " + output.executiveSummary() + " " + String.join(" ", output.keyPoints());
        Set<String> documentWords = words(document);
        goalWords.retainAll(documentWords);
        return !goalWords.isEmpty();
    }

    private Set<String> words(String value) {
        Set<String> words = new HashSet<>();
        if (value == null) return words;
        for (String token : value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (token.length() > 3) words.add(token);
        }
        return words;
    }
}
