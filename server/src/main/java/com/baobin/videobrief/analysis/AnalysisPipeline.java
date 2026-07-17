package com.baobin.videobrief.analysis;

import com.baobin.videobrief.video.VideoAsset;

public interface AnalysisPipeline {

    AnalysisOutput analyze(VideoAsset video, AnalysisSpec spec, ProgressSink progress);

    String answer(VideoAsset video, AnalysisOutput output, String question);

    record AnalysisSpec(String mode, String goal, String language, String detail) {
    }

    @FunctionalInterface
    interface ProgressSink {
        void update(String stage, int percent, String message);
    }
}

