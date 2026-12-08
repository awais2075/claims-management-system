package com.claims.backend.service;

import com.claims.backend.dto.request.CompleteSurveyRequest;
import com.claims.backend.dto.request.ScheduleSurveyRequest;
import com.claims.backend.dto.response.SurveyResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.ConflictException;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.model.ClaimSurvey;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.ClaimDocumentRepository;
import com.claims.backend.repository.ClaimSurveyRepository;
import com.claims.backend.security.AccessService;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Surveyor visits (4.7). The surveyor working on the claim schedules a visit (the claim
 * moves to SURVEY_SCHEDULED) and records the findings (SURVEY_COMPLETED).
 */
@Service
public class SurveyService {

    private final AccessService access;
    private final ClaimAccess claimAccess;
    private final ClaimLifecycle lifecycle;
    private final ClaimViews views;
    private final ClaimSurveyRepository surveys;
    private final ClaimAssignmentRepository assignments;
    private final ClaimDocumentRepository documents;
    private final Clock clock;

    public SurveyService(AccessService access, ClaimAccess claimAccess, ClaimLifecycle lifecycle, ClaimViews views,
                         ClaimSurveyRepository surveys, ClaimAssignmentRepository assignments,
                         ClaimDocumentRepository documents, Clock clock) {
        this.access = access;
        this.claimAccess = claimAccess;
        this.lifecycle = lifecycle;
        this.views = views;
        this.surveys = surveys;
        this.assignments = assignments;
        this.documents = documents;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<SurveyResponse> list(UUID claimId) {
        var actor = access.current();
        if (!actor.isStaff()) {
            throw new AccessDeniedException("Staff only");
        }
        var claim = claimAccess.viewable(claimId, actor);
        return toResponses(surveys.findByClaimIdOrderByCreatedAtAsc(claim.getId()));
    }

    @Transactional
    public SurveyResponse schedule(UUID claimId, ScheduleSurveyRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var transition = lifecycle.transition(claim, ClaimLifecycle.SURVEY_SCHEDULED);
        lifecycle.checkMayMake(transition, claim, actor);
        var surveyor = assignments.findByClaimIdAndEndedAtIsNull(claim.getId()).stream()
            .filter(a -> a.getAssignmentRole().equals(ClaimLifecycle.SURVEYOR)).findFirst()
            .orElseThrow(() -> new BusinessRuleException("NO_SURVEYOR",
                "A surveyor must pick up the claim before a visit is scheduled."));

        var survey = new ClaimSurvey();
        survey.setClaimId(claim.getId());
        survey.setSurveyorId(surveyor.getAssigneeId());
        survey.setScheduledAt(request.scheduledAt().toInstant());
        survey.setLocation(request.location().trim());
        surveys.save(survey);

        var details = new LinkedHashMap<String, Object>();
        details.put("surveyId", survey.getId().toString());
        details.put("scheduledAt", request.scheduledAt().toString());
        details.put("location", survey.getLocation());
        lifecycle.record(claim.getId(), ClaimEventType.SURVEY_SCHEDULED, e -> {
            e.setDetails(lifecycle.toJson(details));
            e.setVisibleToClaimant(true);
        });
        lifecycle.move(claim, transition, null, null);
        return toResponses(List.of(survey)).getFirst();
    }

    @Transactional
    public SurveyResponse complete(UUID claimId, UUID surveyId, CompleteSurveyRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var transition = lifecycle.transition(claim, ClaimLifecycle.SURVEY_COMPLETED);
        lifecycle.checkMayMake(transition, claim, actor);
        var survey = surveys.findById(surveyId).filter(s -> s.getClaimId().equals(claim.getId()))
            .orElseThrow(() -> new NotFoundException("Survey not found: " + surveyId));
        if (survey.getCompletedAt() != null) {
            throw new ConflictException("SURVEY_ALREADY_COMPLETED", "This survey has already been completed.");
        }
        if (request.reportDocumentId() != null
                && documents.findById(request.reportDocumentId()).filter(d -> d.getClaimId().equals(claim.getId())).isEmpty()) {
            throw new BusinessRuleException("DOCUMENT_NOT_ON_CLAIM", "The report must be a document uploaded to this claim.");
        }
        survey.setCompletedAt(clock.instant());
        survey.setFindings(request.findings().trim());
        survey.setAssessedAmount(request.assessedAmount());
        survey.setReportDocumentId(request.reportDocumentId());

        var details = new LinkedHashMap<String, Object>();
        details.put("surveyId", survey.getId().toString());
        details.put("assessedAmount", request.assessedAmount());
        lifecycle.record(claim.getId(), ClaimEventType.SURVEY_COMPLETED, e -> {
            e.setDetails(lifecycle.toJson(details));
            e.setVisibleToClaimant(true);
        });
        lifecycle.move(claim, transition, null, null);
        return toResponses(List.of(survey)).getFirst();
    }

    private List<SurveyResponse> toResponses(List<ClaimSurvey> list) {
        var people = views.people(list.stream().flatMap(s -> Stream.of(s.getSurveyorId())).toList());
        return list.stream().map(s -> new SurveyResponse(s.getId(), ClaimViews.ref(s.getSurveyorId(), people),
            s.getScheduledAt(), s.getLocation(), s.getCompletedAt(), s.getFindings(), s.getAssessedAmount(),
            s.getReportDocumentId())).toList();
    }
}
