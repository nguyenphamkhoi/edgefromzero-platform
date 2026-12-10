package com.edgefromzero.identity.dataexport.api;

import com.edgefromzero.identity.dataexport.application.DownloadExport;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-12: the emailed single-use token is the authorisation; the ZIP is streamed once. */
@RestController
@RequestMapping("/api/v1/public/exports")
class ExportDownloadController {

    private static final MediaType ZIP = MediaType.parseMediaType("application/zip");

    private final DownloadExport download;

    ExportDownloadController(DownloadExport download) {
        this.download = download;
    }

    @PostMapping("/download")
    ResponseEntity<Resource> downloadExport(@Valid @RequestBody DownloadExportRequest request) {
        var file = download.open(request.token());
        var disposition = ContentDisposition.attachment()
                .filename("edgefromzero-export-" + file.date() + ".zip")
                .build();
        return ResponseEntity.ok()
                .contentType(ZIP)
                .contentLength(file.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(new InputStreamResource(file.content()));
    }
}
