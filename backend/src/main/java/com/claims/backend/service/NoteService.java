package com.claims.backend.service;

import com.claims.backend.dto.request.NoteRequest;
import com.claims.backend.dto.response.NoteResponse;
import com.claims.backend.model.ClaimNote;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.repository.ClaimNoteRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Internal staff notes on a claim (4.7), never shown to claimants. */
@Service
public class NoteService {

    private final AccessService access;
    private final ClaimAccess claimAccess;
    private final ClaimLifecycle lifecycle;
    private final ClaimViews views;
    private final ClaimNoteRepository notes;

    public NoteService(AccessService access, ClaimAccess claimAccess, ClaimLifecycle lifecycle, ClaimViews views,
                       ClaimNoteRepository notes) {
        this.access = access;
        this.claimAccess = claimAccess;
        this.lifecycle = lifecycle;
        this.views = views;
        this.notes = notes;
    }

    @Transactional(readOnly = true)
    public List<NoteResponse> list(UUID claimId) {
        var claim = claimAccess.viewable(claimId, staff());
        var list = notes.findByClaimIdOrderByCreatedAtAsc(claim.getId());
        var people = views.people(list.stream().map(ClaimNote::getCreatedBy).toList());
        return list.stream().map(n -> new NoteResponse(n.getId(), n.getBody(), ClaimViews.ref(n.getCreatedBy(), people),
            n.getCreatedAt())).toList();
    }

    @Transactional
    public NoteResponse add(UUID claimId, NoteRequest request) {
        var actor = staff();
        var claim = claimAccess.viewable(claimId, actor);
        var note = new ClaimNote();
        note.setClaimId(claim.getId());
        note.setBody(request.body().trim());
        notes.saveAndFlush(note);
        lifecycle.record(claim.getId(), ClaimEventType.NOTE_ADDED,
            e -> e.setDetails(lifecycle.toJson(Map.of("noteId", note.getId().toString()))));
        return new NoteResponse(note.getId(), note.getBody(), views.person(actor.id()), note.getCreatedAt());
    }

    private Actor staff() {
        var actor = access.current();
        if (!actor.isStaff()) {
            throw new AccessDeniedException("Staff only");
        }
        return actor;
    }
}
