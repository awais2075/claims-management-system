package com.claims.backend.controller;

import com.claims.backend.dto.request.CompleteSurveyRequest;
import com.claims.backend.dto.request.ScheduleSurveyRequest;
import com.claims.backend.dto.response.SurveyResponse;
import com.claims.backend.service.SurveyService;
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

/** Surveyor visits. Scheduling moves the claim to SURVEY_SCHEDULED, completing to SURVEY_COMPLETED. */
@RestController
@RequestMapping("/api/claims/{id}/surveys")
public class ClaimSurveyController {

    private final SurveyService surveys;

    public ClaimSurveyController(SurveyService surveys) {
        this.surveys = surveys;
    }

    @GetMapping
    public List<SurveyResponse> list(@PathVariable UUID id) {
        return surveys.list(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SurveyResponse schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleSurveyRequest request) {
        return surveys.schedule(id, request);
    }

    @PostMapping("/{surveyId}/completion")
    public SurveyResponse complete(@PathVariable UUID id, @PathVariable UUID surveyId,
                                   @Valid @RequestBody CompleteSurveyRequest request) {
        return surveys.complete(id, surveyId, request);
    }
}
