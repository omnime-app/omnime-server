package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/** AI 제안 한 건. 해석 직후({@code InterpretationController})와 인박스 목록이 같은 모양을 쓴다. */
public record ScheduleProposalResponse(
        UUID id,
        ProposalType type,
        ProposalStatus status,
        double confidence,
        String originalMessage,
        ProposedScheduleResponse proposedSchedule) {

    static ScheduleProposalResponse from(ScheduleProposal proposal) {
        return new ScheduleProposalResponse(
                proposal.id(),
                proposal.type(),
                proposal.status(),
                proposal.confidence(),
                proposal.originalMessage(),
                ProposedScheduleResponse.from(proposal.proposedSchedule()));
    }

    /**
     * 확정 전 초안이라 종료 시각·장소·설명은 비어 있을 수 있다. 제목과 시작 시각은 제안이 성립하는
     * 조건이라 항상 있다 — 제약을 붙여 생성되는 스키마에도 required로 드러낸다.
     */
    public record ProposedScheduleResponse(
            @NotBlank String title,
            @NotNull OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String location,
            String description,
            UUID categoryId) {

        static ProposedScheduleResponse from(ScheduleDraft draft) {
            return new ProposedScheduleResponse(
                    draft.title(),
                    draft.startAt(),
                    draft.endAt(),
                    draft.allDay(),
                    draft.location(),
                    draft.description(),
                    draft.categoryId());
        }
    }
}
