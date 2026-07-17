package com.baobin.videobrief.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AnalysisFeedbackRepository extends JpaRepository<AnalysisFeedback, Long> {
    Optional<AnalysisFeedback> findByJobIdAndOwnerId(String jobId, Long ownerId);
}

