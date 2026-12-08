package com.claims.backend.service;

import com.claims.backend.dto.response.DocumentResponse;
import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.ConflictException;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.model.ClaimDocument;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.DocumentType;
import com.claims.backend.repository.ClaimDocumentRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Claim documents (4.7): photos, reports, quotes and so on. The claimant uploads to their
 * own open claims; staff to open claims in their markets. Claimants see only what they
 * uploaded themselves; staff see everything.
 */
@Service
public class DocumentService {

    public record Download(Resource content, String fileName, String contentType, long sizeBytes) {
    }

    static final Set<String> ALLOWED_TYPES = Set.of("application/pdf", "image/jpeg", "image/png", "image/heic", "image/webp");

    private final AccessService access;
    private final ClaimAccess claimAccess;
    private final ClaimLifecycle lifecycle;
    private final ClaimViews views;
    private final ClaimDocumentRepository documents;
    private final DocumentStorage storage;
    private final ClaimMetrics metrics;

    public DocumentService(AccessService access, ClaimAccess claimAccess, ClaimLifecycle lifecycle, ClaimViews views,
                           ClaimDocumentRepository documents, DocumentStorage storage, ClaimMetrics metrics) {
        this.access = access;
        this.metrics = metrics;
        this.claimAccess = claimAccess;
        this.lifecycle = lifecycle;
        this.views = views;
        this.documents = documents;
        this.storage = storage;
    }

    @Transactional
    public DocumentResponse upload(UUID claimId, DocumentType type, MultipartFile file) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        if (claim.getClosedAt() != null) {
            throw new ConflictException("CLAIM_CLOSED", "Documents can't be added to a closed claim.");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("EMPTY_FILE", "Choose a file to upload.");
        }
        var contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessRuleException("UNSUPPORTED_FILE_TYPE", "Upload a PDF, JPEG, PNG, HEIC or WebP file.");
        }

        var document = new ClaimDocument();
        document.setClaimId(claim.getId());
        document.setDocumentType(type);
        document.setFileName(cleanFileName(file.getOriginalFilename()));
        document.setContentType(contentType);
        var key = claim.getId() + "/" + UUID.randomUUID();
        DocumentStorage.Stored stored;
        try (var in = file.getInputStream()) {
            stored = storage.store(key, in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        document.setStorageKey(key);
        document.setSizeBytes(stored.sizeBytes());
        document.setChecksumSha256(stored.sha256());
        try {
            documents.saveAndFlush(document);
        } catch (RuntimeException e) {
            storage.deleteQuietly(key);
            throw e;
        }

        var details = new LinkedHashMap<String, Object>();
        details.put("documentId", document.getId().toString());
        details.put("documentType", type.name());
        details.put("fileName", document.getFileName());
        lifecycle.record(claim.getId(), ClaimEventType.DOCUMENT_UPLOADED, e -> {
            e.setDetails(lifecycle.toJson(details));
            e.setVisibleToClaimant(actor.isClaimant() || type != DocumentType.SURVEY_REPORT);
        });
        metrics.documentUploaded(type.name(), stored.sizeBytes());
        return toResponse(document, actor);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> list(UUID claimId) {
        var actor = access.current();
        var claim = claimAccess.viewable(claimId, actor);
        return documents.findByClaimIdOrderByCreatedAtAsc(claim.getId()).stream()
            .filter(d -> mayRead(d, actor))
            .map(d -> toResponse(d, actor))
            .toList();
    }

    @Transactional(readOnly = true)
    public Download download(UUID claimId, UUID documentId) {
        var actor = access.current();
        var claim = claimAccess.viewable(claimId, actor);
        var document = documents.findById(documentId)
            .filter(d -> d.getClaimId().equals(claim.getId()) && mayRead(d, actor))
            .orElseThrow(() -> new NotFoundException("Document not found: " + documentId));
        return new Download(storage.open(document.getStorageKey()), document.getFileName(), document.getContentType(),
            document.getSizeBytes());
    }

    private static boolean mayRead(ClaimDocument document, Actor actor) {
        return actor.isStaff() || actor.id().equals(document.getCreatedBy());
    }

    private DocumentResponse toResponse(ClaimDocument d, Actor actor) {
        return new DocumentResponse(d.getId(), d.getDocumentType().name(), d.getFileName(), d.getContentType(),
            d.getSizeBytes(), d.getChecksumSha256(), d.getCreatedAt(),
            actor.isStaff() ? views.person(d.getCreatedBy()) : null);
    }

    /** Keeps only the last path part and safe characters, so the name is fine in a download header. */
    static String cleanFileName(String original) {
        var name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._ -]", "_").strip();
        if (name.isEmpty()) {
            name = "document";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
