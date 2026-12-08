package com.claims.backend.service;

import com.claims.backend.config.ClaimsProperties;
import com.claims.backend.dto.response.ReferenceResponse;
import com.claims.backend.model.ClaimSubStatus;
import com.claims.backend.model.enums.DocumentType;
import com.claims.backend.repository.ClaimStatusRepository;
import com.claims.backend.repository.ClaimSubStatusRepository;
import com.claims.backend.repository.MarketRepository;
import com.claims.backend.repository.RoleRepository;
import com.claims.backend.security.AccessService;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Codes and names the frontend needs for labels and drop-downs. */
@Service
@Transactional(readOnly = true)
public class ReferenceService {

    private static final List<String> STATUS_ORDER = List.of("SUBMITTED", "IN_PROGRESS", "ACTION_REQUIRED", "SETTLED",
        "REJECTED", "WITHDRAWN");

    private final AccessService access;
    private final MarketRepository markets;
    private final ClaimStatusRepository statuses;
    private final ClaimSubStatusRepository subStatuses;
    private final RoleRepository roles;
    private final ClaimsProperties claimsProperties;

    public ReferenceService(AccessService access, MarketRepository markets, ClaimStatusRepository statuses,
                            ClaimSubStatusRepository subStatuses, RoleRepository roles, ClaimsProperties claimsProperties) {
        this.access = access;
        this.markets = markets;
        this.statuses = statuses;
        this.subStatuses = subStatuses;
        this.roles = roles;
        this.claimsProperties = claimsProperties;
    }

    public ReferenceResponse get() {
        var staff = access.current().isStaff();
        var marketList = markets.findAll().stream().filter(m -> m.isActive())
            .sorted(Comparator.comparing(m -> m.getCode()))
            .map(m -> new ReferenceResponse.Market(m.getCode(), m.getName(), m.getCurrencyCode())).toList();
        var claimTypes = claimsProperties.types().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
            .map(t -> new ReferenceResponse.ClaimType(t.getKey(), t.getValue().lossCauses().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .map(c -> new ReferenceResponse.Code(c.getKey(), c.getValue())).toList()))
            .toList();
        var statusList = statuses.findAll().stream()
            .sorted(Comparator.comparingInt(s -> STATUS_ORDER.indexOf(s.getCode())))
            .map(s -> new ReferenceResponse.Code(s.getCode(), s.getName())).toList();
        var documentTypes = Arrays.stream(DocumentType.values()).map(Enum::name).toList();
        if (!staff) {
            return new ReferenceResponse(marketList, claimTypes, statusList, null, null, documentTypes, null);
        }
        var allSubStatuses = subStatuses.findAll().stream()
            .sorted(Comparator.comparingInt((ClaimSubStatus s) -> STATUS_ORDER.indexOf(s.getStatusCode()))
                .thenComparing(ClaimSubStatus::getCode))
            .toList();
        var subStatusList = allSubStatuses.stream()
            .map(s -> new ReferenceResponse.SubStatus(s.getCode(), s.getName(), s.getStatusCode(), s.isTerminal())).toList();
        var rejectionReasons = allSubStatuses.stream().filter(s -> "REJECTED".equals(s.getStatusCode()))
            .map(s -> new ReferenceResponse.Code(s.getCode(), s.getName())).toList();
        var staffRoles = roles.findAll().stream().map(r -> r.getCode()).sorted().toList();
        return new ReferenceResponse(marketList, claimTypes, statusList, subStatusList, rejectionReasons, documentTypes,
            staffRoles);
    }
}
