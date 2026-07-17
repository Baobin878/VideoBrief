package com.baobin.videobrief.video;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VideoAssetRepository extends JpaRepository<VideoAsset, String> {
    List<VideoAsset> findAllByOwnerIdOrderByCreatedAtDesc(Long ownerId);
    Optional<VideoAsset> findByIdAndOwnerId(String id, Long ownerId);
}

