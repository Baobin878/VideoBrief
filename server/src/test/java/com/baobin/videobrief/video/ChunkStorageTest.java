package com.baobin.videobrief.video;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkStorageTest {

    @TempDir Path temporaryDirectory;

    @Test
    void storesDiscoversAndCombinesPartsInOrder() throws Exception {
        ChunkStorage storage = new ChunkStorage(temporaryDirectory.toString());
        String uploadId = UUID.randomUUID().toString();
        storage.store(9L, uploadId, 1, new MockMultipartFile("chunk", "two", "application/octet-stream", "world".getBytes()));
        storage.store(9L, uploadId, 0, new MockMultipartFile("chunk", "one", "application/octet-stream", "hello ".getBytes()));

        assertThat(storage.received(9L, uploadId, 2)).containsExactly(0, 1);
        LocalMediaStorage.StoredMedia media = storage.assemble(
                9L, uploadId, UUID.randomUUID().toString(), "lesson.mp4", "video/mp4", 2
        );
        assertThat(Files.readString(Path.of(media.storagePath()))).isEqualTo("hello world");

        storage.clean(9L, uploadId);
        assertThat(storage.received(9L, uploadId, 2)).isEmpty();
    }
}
