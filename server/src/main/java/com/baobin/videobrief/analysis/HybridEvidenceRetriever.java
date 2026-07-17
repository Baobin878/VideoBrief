package com.baobin.videobrief.analysis;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class HybridEvidenceRetriever {

    private static final int VECTOR_DIMENSIONS = 192;

    public List<AnalysisOutput.Evidence> top(AnalysisOutput output, String query, int limit) {
        Set<String> queryWords = words(query);
        double[] queryVector = vector(query);
        List<ScoredEvidence> scored = new ArrayList<>();
        for (AnalysisOutput.Evidence evidence : output.evidence()) {
            String text = evidence.source() + " " + evidence.claim();
            Set<String> evidenceWords = words(text);
            long overlap = queryWords.stream().filter(evidenceWords::contains).count();
            double lexical = queryWords.isEmpty() ? 0 : overlap / (double) queryWords.size();
            double vector = cosine(queryVector, vector(text));
            scored.add(new ScoredEvidence(evidence, lexical * 0.65 + vector * 0.35));
        }
        return scored.stream()
                .sorted(Comparator.comparingDouble(ScoredEvidence::score).reversed())
                .limit(Math.max(1, limit))
                .map(ScoredEvidence::evidence)
                .toList();
    }

    private Set<String> words(String value) {
        Set<String> result = new HashSet<>();
        if (value == null) return result;
        Arrays.stream(value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(token -> token.length() > 2)
                .forEach(result::add);
        return result;
    }

    private double[] vector(String value) {
        double[] result = new double[VECTOR_DIMENSIONS];
        for (String word : words(value)) {
            int hash = word.hashCode();
            int index = Math.floorMod(hash, VECTOR_DIMENSIONS);
            result[index] += (hash & 1) == 0 ? 1d : -1d;
        }
        return result;
    }

    private double cosine(double[] left, double[] right) {
        double dot = 0, leftNorm = 0, rightNorm = 0;
        for (int index = 0; index < left.length; index++) {
            dot += left[index] * right[index];
            leftNorm += left[index] * left[index];
            rightNorm += right[index] * right[index];
        }
        if (leftNorm == 0 || rightNorm == 0) return 0;
        return Math.max(0, dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm)));
    }

    private record ScoredEvidence(AnalysisOutput.Evidence evidence, double score) {
    }
}
