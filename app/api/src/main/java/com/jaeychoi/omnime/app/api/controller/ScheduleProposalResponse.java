package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * AI 제안 한 건. 해석 직후({@code InterpretationController})와 인박스 목록이 같은 모양을 쓴다.
 *
 * <p>{@code groupId}는 같은 입력에서 함께 나온 제안들을 묶는다 — 시간표 사진 한 장이 제안 다섯 건이
 * 되면 사용자는 그것을 한 덩어리로 본다. 한 건짜리 해석에는 묶을 것이 없어 비어 있다.
 *
 * <p>{@code truncated}는 입력에 서버 상한보다 많은 일정이 있었다는 뜻이다. 이 값을 내려보내지 않으면
 * 초과분이 조용히 사라지고, 그건 한 건만 뽑던 시절의 버그를 상한만 옮겨 되풀이하는 것이다.
 *
 * <p>{@code targetCandidates}는 <b>사용자가 고를 후보</b>다. 그럴듯한 일정이 둘 이상이라 서버가 하나를
 * 정하지 못했을 때만 차 있고({@code reviewReason}이 {@code TARGET_AMBIGUOUS}), 순서는 그럴듯한 것부터다.
 * 나머지 경우에는 <b>빈 배열</b>이다.
 *
 * <p>{@code targetScheduleIds}는 변경·취소가 가리키는 확정 일정들이다. 클라이언트는 이 id들로 지금 값을
 * 가져와 무엇이 어떻게 바뀌는지 그린다. 생성에는 <b>빈 배열</b>이고, 변경·취소인데 비어 있으면 서버가
 * 대상을 정하지 못한 것이라({@code reviewReason}이 {@code TARGET_AMBIGUOUS}) 사용자가 골라야 한다.
 *
 * <p>{@code targetScheduleId}는 그 <b>첫 대상</b>이다(없으면 null). 지금 사용자 폰에 깔린 빌드가 이
 * 필드를 읽어서 남겨 뒀을 뿐이라 <b>곧 지운다</b> — 대상이 여럿인 제안에서는 나머지를 보여주지 못하므로
 * 새 클라이언트는 {@code targetScheduleIds}를 읽는다.
 *
 * <p>{@code type}과 {@code reviewReason}은 서로 다른 축이다. 앞은 <b>무엇을 하자는 제안인지</b>
 * (생성·변경·취소)이고 뒤는 <b>왜 사용자에게 물었는지</b>다. {@code reviewReason}이 비어 있으면 확인
 * 없이 반영된 제안이다. 둘을 한 값으로 합치면 취소 제안이 "확인 필요"로만 내려가 클라이언트가 무엇을
 * 하자는 것인지 알 수 없게 된다.
 *
 * <p>{@code originalMessage}와 {@code sourceAssets}가 함께 "무엇을 보고 만든 제안인지"를 이룬다 — 앞은
 * 텍스트 근거, 뒤는 이미지 근거다. 텍스트만으로 만든 제안에서는 {@code sourceAssets}가 <b>빈 배열</b>이다
 * (null이 아니다). {@code sourceAssets}에 읽기 주소가 없는 이유는 {@link SourceAssetResponse}에 적어 뒀다.
 */
public record ScheduleProposalResponse(
        UUID id,
        /** 이 제안을 낳은 요청. 인박스에서 다시 보낼 때 이 id로 건다. 못 찾으면 비어 있다. */
        UUID requestId,
        UUID groupId,
        ProposalType type,
        List<UUID> targetScheduleIds,
        /** 첫 대상만 담는 옛 필드. 앱이 targetScheduleIds로 넘어가면 지운다. */
        UUID targetScheduleId,
        List<TargetCandidateResponse> targetCandidates,
        ProposalStatus status,
        ProposalReviewReason reviewReason,
        double confidence,
        boolean truncated,
        String originalMessage,
        List<SourceAssetResponse> sourceAssets,
        UUID scheduleId,
        ProposedScheduleResponse proposedSchedule) {

    static ScheduleProposalResponse from(
            ScheduleProposal proposal, List<Asset> sourceAssets, List<Schedule> targetCandidates, UUID requestId) {
        return from(proposal, sourceAssets, targetCandidates, requestId, null);
    }

    /**
     * {@code scheduleId}는 수락한 제안이 실제로 무엇이 되었는지다. 제안은 자기가 무엇이 되었는지 알지
     * 못하고 링크는 일정 쪽에만 있어서, 이 값이 없으면 기록에서 확정된 일정으로 건너갈 수 없다.
     * 아직 수락하지 않은 제안에는 비어 있다.
     */
    static ScheduleProposalResponse from(
            ScheduleProposal proposal,
            List<Asset> sourceAssets,
            List<Schedule> targetCandidates,
            UUID requestId,
            UUID scheduleId) {
        return new ScheduleProposalResponse(
                proposal.id(),
                requestId,
                proposal.groupId(),
                proposal.type(),
                proposal.targetScheduleIds(),
                firstTargetOf(proposal),
                TargetCandidateResponse.from(targetCandidates),
                proposal.status(),
                proposal.reviewReason(),
                proposal.confidence(),
                proposal.truncated(),
                proposal.originalMessage(),
                SourceAssetResponse.from(sourceAssets),
                scheduleId,
                ProposedScheduleResponse.from(proposal.proposedSchedule()));
    }

    /** 옛 단수 필드를 채운다. 대상이 없으면 {@code null}이라 예전과 모양이 같다. */
    private static UUID firstTargetOf(ScheduleProposal proposal) {
        return proposal.targetScheduleIds().isEmpty()
                ? null
                : proposal.targetScheduleIds().getFirst();
    }

    /**
     * 확정 전 초안이라 종료 시각·장소·설명은 비어 있을 수 있다. 제목은 제안이 성립하는 조건이라 항상
     * 있다.
     *
     * <p><b>{@code startAt}은 더 이상 항상 있지 않다.</b> 날짜만 말한 변경("9월 13일로 옮겨")은
     * 시각이 바뀌지 않아 비어 있고, 대신 {@code newDate}가 찬다. 취소도 새 시각이 있을 자리가 없다.
     * 둘이 함께 오지는 않으며, 둘 다 오면 서버가 {@code startAt}을 쓴다.
     *
     * <p>{@code recurrence}는 저장하면서도 응답에 없어서, 앱이 수락하기 전에는 "매주 반복"을 보여줄
     * 수 없었다. 반복 여부는 사용자가 수락을 판단하는 근거이지 수락한 뒤에 알 사실이 아니다.
     * {@code startAt}은 반복 일정에서 첫 회차를 가리킨다.
     */
    public record ProposedScheduleResponse(
            @NotBlank String title,
            OffsetDateTime startAt,
            /** 날짜만 바뀌는 변경이 옮겨 갈 날짜. 시각은 대상 일정의 것을 그대로 지킨다. */
            LocalDate newDate,
            OffsetDateTime endAt,
            boolean allDay,
            String location,
            String description,
            UUID categoryId,
            @NotNull DraftRecurrence recurrence,
            OffsetDateTime recurrenceEndAt) {

        static ProposedScheduleResponse from(ScheduleDraft draft) {
            return new ProposedScheduleResponse(
                    draft.title(),
                    draft.startAt(),
                    draft.newDate(),
                    draft.endAt(),
                    draft.allDay(),
                    draft.location(),
                    draft.description(),
                    draft.categoryId(),
                    draft.recurrence(),
                    draft.recurrenceEndAt());
        }
    }

    /**
     * 고를 후보 하나. 사용자가 어느 일정인지 가리려면 제목과 시각이면 충분하다 — 목록에 일정의 모든
     * 필드를 실어 보낼 이유가 없다.
     */
    public record TargetCandidateResponse(
            @NotNull UUID id, @NotBlank String title, @NotNull OffsetDateTime startAt, OffsetDateTime endAt) {

        static List<TargetCandidateResponse> from(List<Schedule> schedules) {
            return schedules == null
                    ? List.of()
                    : schedules.stream()
                            .map(schedule -> new TargetCandidateResponse(
                                    schedule.id(), schedule.title(), schedule.startAt(), schedule.endAt()))
                            .toList();
        }
    }
}
