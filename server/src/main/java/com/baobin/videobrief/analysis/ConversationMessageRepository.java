package com.baobin.videobrief.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, Long> {
    List<ConversationMessage> findAllByJobIdAndOwnerIdOrderByCreatedAt(String jobId, Long ownerId);
}

