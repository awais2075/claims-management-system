package com.claims.backend.controller;

import com.claims.backend.dto.response.DocumentResponse;
import com.claims.backend.model.enums.DocumentType;
import com.claims.backend.service.DocumentService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/claims/{id}/documents")
public class ClaimDocumentController {

    private final DocumentService documents;

    public ClaimDocumentController(DocumentService documents) {
        this.documents = documents;
    }

    @GetMapping
    public List<DocumentResponse> list(@PathVariable UUID id) {
        return documents.list(id);
    }

    /** Upload as multipart/form-data: {@code file} plus {@code documentType} (PHOTO, POLICE_REPORT, ...). Max 10 MB. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentResponse upload(@PathVariable UUID id, @RequestParam DocumentType documentType,
                                   @RequestPart("file") MultipartFile file) {
        return documents.upload(id, documentType, file);
    }

    @GetMapping("/{documentId}/content")
    public ResponseEntity<Resource> download(@PathVariable UUID id, @PathVariable UUID documentId) {
        var download = documents.download(id, documentId);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(download.contentType()))
            .contentLength(download.sizeBytes())
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(download.fileName(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .body(download.content());
    }
}
