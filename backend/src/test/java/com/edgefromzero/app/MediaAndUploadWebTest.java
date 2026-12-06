package com.edgefromzero.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.storage.StorageConfig;
import com.edgefromzero.common.web.RequestIdFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

/** Web layer only, no Docker: the local {@code /media} mapping, the security rules for it and the 413 answer. */
@WebMvcTest
@ActiveProfiles("local")
@Import({
    SecurityConfig.class,
    com.edgefromzero.common.web.RateLimitConfig.class,
    com.edgefromzero.common.web.ClientIpResolver.class,
    com.edgefromzero.common.time.ClockConfig.class,
    StorageConfig.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    MediaAndUploadWebTest.UploadStub.class
})
class MediaAndUploadWebTest {

    private static final Path ROOT = createFiles();

    @Autowired
    private MockMvc mvc;

    private static Path createFiles() {
        try {
            var root = Files.createTempDirectory("efz-media");
            Files.createDirectories(root.resolve("public/avatars"));
            Files.createDirectories(root.resolve("private"));
            Files.writeString(root.resolve("public/avatars/a.txt"), "public-file", StandardCharsets.UTF_8);
            Files.writeString(root.resolve("private/secret.txt"), "secret", StandardCharsets.UTF_8);
            return root;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("platform.storage.root", ROOT::toString);
    }

    @Test
    void media_anonymousRequestForPublicFile_isServed() throws Exception {
        mvc.perform(get("/media/avatars/a.txt"))
                .andExpect(status().isOk())
                .andExpect(content().string("public-file"));
    }

    @Test
    void media_pathIntoPrivateArea_isNotServed() throws Exception {
        mvc.perform(get("/media/private/secret.txt")).andExpect(status().isNotFound());
        mvc.perform(get("/media/../private/secret.txt")).andExpect(status().is4xxClientError());
    }

    @Test
    void upload_tooLarge_isAnswered413WithImageTooLarge() throws Exception {
        var file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1});
        mvc.perform(multipart("/api/v1/public/stub-upload").file(file))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
    }

    /** Stands in for a real upload endpoint: the container raises this exception for an oversized part. */
    @RestController
    static class UploadStub {

        @PostMapping("/api/v1/public/stub-upload")
        void upload(MultipartFile file) {
            throw new MaxUploadSizeExceededException(10L * 1024 * 1024);
        }
    }
}
