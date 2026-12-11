package com.edgefromzero.content.post.api;

import com.edgefromzero.content.post.application.PostImageView;
import com.edgefromzero.content.post.application.PostImages;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** CMS-07: Post image upload and the cover picker's list; {@code POST_IMAGE_UPLOAD} is checked on the application. */
@RestController
@RequestMapping("/api/v1/posts/images")
class PostImageController {

    private final PostImages images;

    PostImageController(PostImages images) {
        this.images = images;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PostImageView uploadPostImage(
            Authentication authentication,
            @RequestPart("file") MultipartFile file,
            @RequestParam(name = "alt", required = false) @Nullable String alt) {
        try (var content = file.getInputStream()) {
            return images.uploadPostImage(PostController.editor(authentication), content, alt);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    @GetMapping
    List<PostImageView> listRecentPostImages(
            Authentication authentication,
            @RequestParam(required = false) @Nullable UUID postId,
            @RequestParam(defaultValue = "30") int size) {
        return images.listRecentPostImages(PostController.editor(authentication), postId, size);
    }
}
