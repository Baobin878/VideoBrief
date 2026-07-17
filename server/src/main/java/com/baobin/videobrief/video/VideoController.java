package com.baobin.videobrief.video;

import com.baobin.videobrief.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/videos")
public class VideoController {

    private final VideoService videoService;
    private final ChunkUploadService chunkUploads;

    public VideoController(VideoService videoService, ChunkUploadService chunkUploads) {
        this.videoService = videoService;
        this.chunkUploads = chunkUploads;
    }

    @GetMapping
    List<VideoService.VideoView> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return videoService.list(user);
    }

    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    VideoService.VideoView upload(@AuthenticationPrincipal AuthenticatedUser user,
                                  @RequestPart("file") MultipartFile file,
                                  @RequestParam(required = false) String title) {
        return videoService.upload(user, file, title);
    }

    @PostMapping("/uploads")
    ChunkUploadService.UploadView initiateUpload(@AuthenticationPrincipal AuthenticatedUser user,
                                                  @RequestBody ChunkUploadService.InitiateRequest request) {
        return chunkUploads.initiate(user, request);
    }

    @GetMapping("/uploads/{id}")
    ChunkUploadService.UploadView uploadStatus(@AuthenticationPrincipal AuthenticatedUser user,
                                                @PathVariable String id) {
        return chunkUploads.status(user, id);
    }

    @PutMapping(path = "/uploads/{id}/parts/{index}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ChunkUploadService.UploadView uploadPart(@AuthenticationPrincipal AuthenticatedUser user,
                                              @PathVariable String id,
                                              @PathVariable int index,
                                              @RequestPart("chunk") MultipartFile chunk) {
        return chunkUploads.storePart(user, id, index, chunk);
    }

    @PostMapping("/uploads/{id}/complete")
    VideoService.VideoView completeUpload(@AuthenticationPrincipal AuthenticatedUser user,
                                          @PathVariable String id) {
        return chunkUploads.complete(user, id);
    }
    @PostMapping("/import")
    VideoService.VideoView importUrl(@AuthenticationPrincipal AuthenticatedUser user,
                                     @Valid @RequestBody ImportRequest request) {
        return videoService.importUrl(user, request.url(), request.title());
    }

    @GetMapping("/{id}/playback")
    ResponseEntity<Resource> playback(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        VideoService.Playback playback = videoService.playback(user, id);
        if (playback.redirect() != null) {
            return ResponseEntity.status(302).location(playback.redirect()).build();
        }
        MediaType contentType = playback.contentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(playback.contentType());
        return ResponseEntity.ok()
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .contentType(contentType)
                .body(playback.resource());
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        videoService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    public record ImportRequest(
            @NotBlank String url,
            @Size(max = 255) String title
    ) {
    }
}

