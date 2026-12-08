package com.claims.backend.controller;

import com.claims.backend.dto.request.NoteRequest;
import com.claims.backend.dto.response.NoteResponse;
import com.claims.backend.service.NoteService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal staff notes; claimants never see them. */
@RestController
@RequestMapping("/api/claims/{id}/notes")
public class ClaimNoteController {

    private final NoteService notes;

    public ClaimNoteController(NoteService notes) {
        this.notes = notes;
    }

    @GetMapping
    public List<NoteResponse> list(@PathVariable UUID id) {
        return notes.list(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse add(@PathVariable UUID id, @Valid @RequestBody NoteRequest request) {
        return notes.add(id, request);
    }
}
