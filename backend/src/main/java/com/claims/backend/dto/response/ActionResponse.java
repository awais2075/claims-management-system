package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Something the signed-in person can do to the claim right now, so the frontend shows
 * only the buttons that will work.
 *
 * @param action      PICK_UP, RELEASE, REASSIGN, MOVE, REQUEST_DOCUMENTS, APPROVE,
 *                    SCHEDULE_SURVEY, COMPLETE_SURVEY, REJECT, WITHDRAW, UPLOAD_DOCUMENT or ADD_NOTE
 * @param toSubStatus for status moves: where the claim goes
 * @param roles       for PICK_UP, RELEASE and REASSIGN: the roles it applies to
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActionResponse(String action, String toSubStatus, Boolean requiresReason, List<String> roles) {

    public static ActionResponse simple(String action) {
        return new ActionResponse(action, null, null, null);
    }
}
