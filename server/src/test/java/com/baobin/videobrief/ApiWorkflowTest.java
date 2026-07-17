package com.baobin.videobrief;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "videobrief.upload-directory=target/test-uploads"
})
@AutoConfigureMockMvc
class ApiWorkflowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void userCanUploadAnalyzeAndExportVideo() throws Exception {
        String username = "user_" + UUID.randomUUID().toString().substring(0, 8);
        String authBody = mvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content("""
                                {"username":"%s","password":"correct-horse-battery-staple"}
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(authBody).get("token").asText();

        MockMultipartFile file = new MockMultipartFile(
                "file", "lesson.mp4", "video/mp4", "small-test-video".getBytes()
        );
        String videoBody = mvc.perform(multipart("/api/videos/upload")
                        .file(file)
                        .param("title", "Interview lesson")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String videoId = json.readTree(videoBody).get("id").asText();

        String jobBody = mvc.perform(post("/api/videos/{videoId}/analyses", videoId)
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {"mode":"STUDY","language":"English","detail":"DETAILED","goal":"Prepare interview notes"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String jobId = json.readTree(jobBody).get("id").asText();

        JsonNode job = awaitCompletedJob(jobId, token);
        assertThat(job.get("state").asText()).isEqualTo("COMPLETED");
        assertThat(job.at("/result/keyPoints").isArray()).isTrue();

        String markdown = mvc.perform(get("/api/analyses/{id}/export", jobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(markdown).contains("# Interview lesson", "## Evidence");
    }

    private JsonNode awaitCompletedJob(String id, String token) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        JsonNode body;
        do {
            String response = mvc.perform(get("/api/analyses/{id}", id)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            body = json.readTree(response);
            if (!body.get("state").asText().matches("QUEUED|RUNNING")) return body;
            Thread.sleep(25);
        } while (Instant.now().isBefore(deadline));
        throw new AssertionError("Analysis did not complete before the test deadline");
    }
}
