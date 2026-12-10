package com.edgefromzero.identity.dataexport.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/public/exports/download}. The token is a secret: it never reaches a log. */
public record DownloadExportRequest(
        @NotBlank @Size(max = 256) String token) {

    @Override
    public String toString() {
        return "DownloadExportRequest[***]";
    }
}
