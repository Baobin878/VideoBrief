package com.baobin.videobrief.video;

import com.baobin.videobrief.auth.AuthenticatedUser;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class VideoService {

    private final VideoAssetRepository videos;
    private final LocalMediaStorage storage;
    private final PublicUrlValidator urlValidator;

    public VideoService(VideoAssetRepository videos,
                        LocalMediaStorage storage,
                        PublicUrlValidator urlValidator) {
        this.videos = videos;
        this.storage = storage;
        this.urlValidator = urlValidator;
    }

    @Transactional(readOnly = true)
    public List<VideoView> list(AuthenticatedUser user) {
        return videos.findAllByOwnerIdOrderByCreatedAtDesc(user.id()).stream().map(this::view).toList();
    }

    @Transactional
    public VideoView upload(AuthenticatedUser user, MultipartFile file, String requestedTitle) {
        String id = UUID.randomUUID().toString();
        String title = normalizeTitle(requestedTitle, file == null ? null : file.getOriginalFilename());
        VideoAsset video = new VideoAsset(id, user.id(), title, VideoAsset.SourceType.UPLOAD, VideoAsset.Status.PROCESSING);
        videos.save(video);
        LocalMediaStorage.StoredMedia stored = storage.store(user.id(), id, file);
        video.attachUpload(stored.storagePath(), stored.contentType(), stored.sizeBytes());
        return view(videos.save(video));
    }

    @Transactional
    public VideoView importUrl(AuthenticatedUser user, String rawUrl, String requestedTitle) {
        URI url = urlValidator.validate(rawUrl);
        String title = normalizeTitle(requestedTitle, url.getHost());
        VideoAsset video = new VideoAsset(
                UUID.randomUUID().toString(), user.id(), title,
                VideoAsset.SourceType.PUBLIC_URL, VideoAsset.Status.PROCESSING
        );
        video.attachPublicUrl(url.toString());
        return view(videos.save(video));
    }

    @Transactional(readOnly = true)
    public VideoAsset requireOwned(AuthenticatedUser user, String id) {
        return videos.findByIdAndOwnerId(id, user.id())
                .orElseThrow(() -> new NoSuchElementException("Video not found"));
    }

    @Transactional(readOnly = true)
    public VideoView viewOwned(AuthenticatedUser user, String id) {
        return view(requireOwned(user, id));
    }

    @Transactional
    public VideoView registerStored(AuthenticatedUser user, String id, String title, LocalMediaStorage.StoredMedia media) {
        VideoAsset video = new VideoAsset(id, user.id(), title, VideoAsset.SourceType.UPLOAD, VideoAsset.Status.PROCESSING);
        video.attachUpload(media.storagePath(), media.contentType(), media.sizeBytes());
        return view(videos.save(video));
    }
    @Transactional(readOnly = true)
    public Playback playback(AuthenticatedUser user, String id) {
        VideoAsset video = requireOwned(user, id);
        if (video.getSourceType() == VideoAsset.SourceType.PUBLIC_URL) {
            return new Playback(null, URI.create(video.getSourceUrl()), video.getContentType());
        }
        Resource resource = storage.load(video.getStoragePath());
        return new Playback(resource, null, video.getContentType());
    }

    @Transactional
    public void delete(AuthenticatedUser user, String id) {
        VideoAsset video = requireOwned(user, id);
        storage.delete(video.getStoragePath());
        videos.delete(video);
    }

    private String normalizeTitle(String requested, String fallback) {
        String title = requested == null || requested.isBlank() ? fallback : requested;
        title = title == null || title.isBlank() ? "Untitled video" : title.trim();
        if (title.length() > 255) {
            throw new IllegalArgumentException("Video title cannot exceed 255 characters");
        }
        return title;
    }

    private VideoView view(VideoAsset video) {
        return new VideoView(
                video.getId(), video.getTitle(), video.getSourceType(), video.getStatus(),
                video.getSourceUrl(), video.getContentType(), video.getSizeBytes(), video.getCreatedAt()
        );
    }

    public record VideoView(
            String id,
            String title,
            VideoAsset.SourceType sourceType,
            VideoAsset.Status status,
            String sourceUrl,
            String contentType,
            Long sizeBytes,
            java.time.Instant createdAt
    ) {
    }

    public record Playback(Resource resource, URI redirect, String contentType) {
    }
}

