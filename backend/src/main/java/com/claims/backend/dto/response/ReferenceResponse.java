package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Lists the frontend needs for labels and drop-downs. Sub-statuses and rejection reasons are for staff only. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReferenceResponse(
        List<Market> markets,
        List<ClaimType> claimTypes,
        List<Code> statuses,
        List<SubStatus> subStatuses,
        List<Code> rejectionReasons,
        List<String> documentTypes,
        List<String> staffRoles) {

    public record Market(String code, String name, String currencyCode) {
    }

    public record ClaimType(String code, List<Code> lossCauses) {
    }

    public record Code(String code, String name) {
    }

    public record SubStatus(String code, String name, String statusCode, boolean terminal) {
    }
}
