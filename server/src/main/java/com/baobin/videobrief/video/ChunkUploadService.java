package com.baobin.videobrief.video;

import com.baobin.videobrief.auth.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class ChunkUploadService {

    public static final int CHUNK_BYTES = 5 * 1024 * 1024;
    private static final long MAX_VIDEO_BYTES = 2L * 1024 * 1024 * 1024;

    private final ChunkUploadRepository uploads;
    private final ChunkStorage storage;
    private final VideoService videos;

    public ChunkUploadService(ChunkUploadRepository uploads, ChunkStorage storage, VideoService videos) {
        this.uploads = uploads;
        this.storage = storage;
        this.videos = videos;
    }

    @Transactional
    public UploadView initiate(AuthenticatedUser user, InitiateRequest request) {
        String filename = storage.safeFilename(request.filename());
        String contentType = request.contentType() == null ? "application/octet-stream" : request.contentType().trim();
        if (!contentType.toLowerCase().startsWith("video/")) throw new IllegalArgumentException("Only video files are accepted");
        if (request.totalBytes() <= 0 || request.totalBytes() > MAX_VIDEO_BYTES) {
            throw new IllegalArgumentException("Video size must be between 1 byte and 2 GB");
        }
        int expectedParts = (int) Math.ceil((double) request.totalBytes() / CHUNK_BYTES);
        if (request.totalParts() != expectedParts) throw new IllegalArgumentException("The upload part count is invalid");
        String title = request.title() == null || request.title().isBlank() ? filename : request.title().trim();
        if (title.length() > 255) throw new IllegalArgumentException("Video title cannot exceed 255 characters");
        ChunkUpload upload = uploads.save(new ChunkUpload(
                UUID.randomUUID().toString(), user.id(), filename, title, contentType,
                request.totalBytes(), request.totalParts()
        ));
        return view(upload);
    }

    @Transactional(readOnly = true)
    public UploadView status(AuthenticatedUser user, String id) {
        return view(requireOwned(user, id));
    }

    public UploadView storePart(AuthenticatedUser user, String id, int index, MultipartFile chunk) {
        ChunkUpload upload = requireOwned(user, id);
        if (upload.isCompleted()) return view(upload);
        if (index < 0 || index >= upload.getTotalParts()) throw new IllegalArgumentException("Upload part index is invalid");
        long expectedMaximum = index == upload.getTotalParts() - 1
                ? upload.getTotalBytes() - (long) index * CHUNK_BYTES
                : CHUNK_BYTES;
        if (chunk == null || chunk.isEmpty() || chunk.getSize() > expectedMaximum) {
            throw new IllegalArgumentException("Upload part size is invalid");
        }
        storage.store(user.id(), id, index, chunk);
        return view(upload);
    }

    @Transactional
    public VideoService.VideoView complete(AuthenticatedUser user, String id) {
        ChunkUpload upload = requireOwned(user, id);
        if (upload.isCompleted()) return videos.viewOwned(user, upload.getVideoId());
        List<Integer> received = storage.received(user.id(), id, upload.getTotalParts());
        if (received.size() != upload.getTotalParts()) throw new IllegalStateException("Upload is incomplete");
        String videoId = UUID.randomUUID().toString();
        LocalMediaStorage.StoredMedia media = storage.assemble(
                user.id(), id, videoId, upload.getFilename(), upload.getContentType(), upload.getTotalParts()
        );
        if (media.sizeBytes() != upload.getTotalBytes()) {
            throw new IllegalStateException("Combined upload size does not match the original video");
        }
        VideoService.VideoView video = videos.registerStored(user, videoId, upload.getTitle(), media);
        upload.complete(videoId);
        uploads.save(upload);
        storage.clean(user.id(), id);
        return video;
    }

    private ChunkUpload requireOwned(AuthenticatedUser user, String id) {
        return uploads.findByIdAndOwnerId(id, user.id())
                .orElseThrow(() -> new NoSuchElementException("Upload session not found"));
    }

    private UploadView view(ChunkUpload upload) {
        return new UploadView(
                upload.getId(), upload.getFilename(), upload.getTotalBytes(), upload.getTotalParts(),
                storage.received(upload.getOwnerId(), upload.getId(), upload.getTotalParts()),
                upload.isCompleted(), upload.getVideoId(), upload.getCreatedAt()
        );
    }

    public record InitiateRequest(String filename, String title, String contentType, long totalBytes, int totalParts) {
    }

    public record UploadView(String id, String filename, long totalBytes, int totalParts,
                             List<Integer> receivedParts, boolean completed, String videoId,
                             java.time.Instant createdAt) {
    }
}
