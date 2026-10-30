package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.RosterTemplateApiSpec;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.template.DeleteRosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;

import lombok.RequiredArgsConstructor;

/** 모임의 근무 규칙(틀) — 포지션·근무 시간대·필요 인원·근무 조건·짝을 저장해 두고 근무표를 만들 때 고른다. 모임장만. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/teams/{teamId}/roster-templates")
public class RosterTemplateController implements RosterTemplateApiSpec {

    private final ListRosterTemplates listRosterTemplates;
    private final SaveRosterTemplate saveRosterTemplate;
    private final DeleteRosterTemplate deleteRosterTemplate;

    @Override
    @GetMapping
    public List<RosterTemplateSummaryResponse> listRosterTemplates(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        return listRosterTemplates.list(AuthenticatedUserId.of(accessToken), teamId).stream()
                .map(RosterTemplateSummaryResponse::from)
                .toList();
    }

    @Override
    @GetMapping("/{templateId}")
    public RosterTemplateResponse getRosterTemplate(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID templateId) {
        return RosterTemplateResponse.from(
                listRosterTemplates.get(AuthenticatedUserId.of(accessToken), teamId, templateId));
    }

    @Override
    @PostMapping
    public ResponseEntity<RosterTemplateResponse> createRosterTemplate(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @RequestBody RosterTemplateRequest request) {
        RosterTemplate created = saveRosterTemplate.create(
                AuthenticatedUserId.of(accessToken), teamId, request.name(), request.rulesOrEmpty());
        return ResponseEntity.status(HttpStatus.CREATED).body(RosterTemplateResponse.from(created));
    }

    @Override
    @PutMapping("/{templateId}")
    public RosterTemplateResponse editRosterTemplate(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @PathVariable UUID templateId,
            @RequestBody RosterTemplateRequest request) {
        return RosterTemplateResponse.from(saveRosterTemplate.edit(
                AuthenticatedUserId.of(accessToken), teamId, templateId, request.name(), request.rulesOrEmpty()));
    }

    @Override
    @DeleteMapping("/{templateId}")
    public ResponseEntity<Void> deleteRosterTemplate(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID templateId) {
        deleteRosterTemplate.delete(AuthenticatedUserId.of(accessToken), teamId, templateId);
        return ResponseEntity.noContent().build();
    }

    /** @param rules 규칙 덩어리. 근무 시간대가 하나도 없으면 400 */
    public record RosterTemplateRequest(String name, RuleBookBody rules) {

        RuleBook rulesOrEmpty() {
            return (rules == null ? new RuleBookBody(null, null, null, null, null, null, null, null) : rules)
                    .toDomain();
        }
    }

    public record RosterTemplateResponse(
            UUID id, UUID teamId, String name, RuleBookBody rules, Instant createdAt, Instant updatedAt) {

        static RosterTemplateResponse from(RosterTemplate template) {
            return new RosterTemplateResponse(
                    template.id(),
                    template.teamId(),
                    template.name(),
                    RuleBookBody.from(template.body()),
                    template.createdAt(),
                    template.updatedAt());
        }
    }

    /**
     * 근무 규칙 고르기 목록 한 줄 — "포지션 3 · 근무 시간대 2 · 하루 평일 7명 · 주말 9명 · 근무 조건 9개".
     *
     * @param conditionCount 켜 둔 근무 조건 수
     */
    public record RosterTemplateSummaryResponse(
            UUID id,
            String name,
            int positionCount,
            int shiftCount,
            int weekdayDailyTotal,
            int weekendDailyTotal,
            int conditionCount,
            Instant updatedAt) {

        static RosterTemplateSummaryResponse from(RosterTemplate template) {
            RuleBook body = template.body();
            return new RosterTemplateSummaryResponse(
                    template.id(),
                    template.name(),
                    body.positions().size(),
                    body.shifts().size(),
                    body.dailyTotal(false),
                    body.dailyTotal(true),
                    body.conditions().size(),
                    template.updatedAt());
        }
    }
}
