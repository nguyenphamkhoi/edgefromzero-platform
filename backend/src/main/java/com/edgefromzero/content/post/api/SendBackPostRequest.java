package com.edgefromzero.content.post.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The Review comment that goes back to the Author with the Post. */
public record SendBackPostRequest(
        @NotBlank @Size(max = 1000) String comment) {}
