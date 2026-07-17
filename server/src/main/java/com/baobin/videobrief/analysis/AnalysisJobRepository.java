package com.baobin.videobrief.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, String> {
    List<AnalysisJob> findAllByOwnerIdOrderByCreatedAtDesc(Long ownerId);
    Optional<AnalysisJob> findByIdAndOwnerId(String id, Long ownerId);
    Optional<AnalysisJob> findFirstByOwnerIdAndFingerprintAndStateInOrderByCreatedAtDesc(
            Long ownerId, String fingerprint, Collection<AnalysisJob.State> states
    );
    List<AnalysisJob> findAllByStateIn(Collection<AnalysisJob.State> states);
}

