package com.baobin.videobrief.analysis;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class AnalysisJobRecovery {

    private final AnalysisJobService jobs;

    public AnalysisJobRecovery(AnalysisJobService jobs) {
        this.jobs = jobs;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedWork() {
        jobs.recoverInterrupted();
    }
}
