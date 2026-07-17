package com.baobin.videobrief.video;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChunkUploadRepository extends JpaRepository<ChunkUpload, String> {
    Optional<ChunkUpload> findByIdAndOwnerId(String id, Long ownerId);
}
