package com.supermariohackathon.storage;

import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.storage.LocalFileStorage.LocalDownload;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/files/local")
public class LocalFileDownloadController {

    private final FileStorage fileStorage;

    public LocalFileDownloadController(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    @GetMapping("/{token}")
    public ResponseEntity<byte[]> download(@PathVariable String token) {
        if (!(fileStorage instanceof LocalFileStorage localFileStorage)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Download link is invalid or expired");
        }
        LocalDownload download = localFileStorage.consume(token)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Download link is invalid or expired"));
        byte[] content = localFileStorage.read(download.bucket(), download.key());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(download.mimeType()));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(download.filename(), StandardCharsets.UTF_8)
                .build());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("no-store");
        return new ResponseEntity<>(content, headers, HttpStatus.OK);
    }
}
