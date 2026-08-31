package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 기록 한 줄 — AI에 보낸 요청 하나와 그 결과.
 *
 * <p>{@code inputSource}는 열린 키다. 직접 입력이면 모달리티 이름({@code text} {@code image})이고,
 * 연동에서 왔으면 제공자 키({@code slack} …)다. 앱이 모르는 키가 올 수 있으므로 문자열로 내려보낸다 —
 * 제공자가 늘 때마다 앱이 먼저 나가야 한다면 그건 계약이 잘못된 것이다.
 *
 * <p>{@code proposals}는 비어 있을 수 있다. 일정을 찾지 못했거나, 실패했거나, 아직 처리 중인 요청이다.
 * {@code status}가 그 셋을 가른다 — 앱이 "일정이 없었어요"와 "다시 시도하세요"를 섞지 않으려면
 * {@code NO_SCHEDULE}과 {@code FAILED}가 갈라져 있어야 한다.
 *
 * <p>제안은 인박스와 <b>같은 모양</b>({@link ScheduleProposalResponse})이다. 기록에서도 제목·시작
 * 시각·근거 사진이 그대로 필요하고, 모양을 따로 두면 같은 것을 두 벌 그리게 된다.
 */
public record InterpretationHistoryResponse(
        UUID requestId,
        String inputSource,
        InterpretationJobStatus status,
        String inputText,
        List<SourceAssetResponse> inputAssets,
        boolean retryable,
        OffsetDateTime requestedAt,
        List<ScheduleProposalResponse> proposals) {

    static InterpretationHistoryResponse from(
            InterpretationHistoryEntry entry, Map<UUID, List<Asset>> sourceAssets, List<Asset> inputAssets) {
        InterpretationJob request = entry.request();
        return new InterpretationHistoryResponse(
                request.id(),
                request.inputSource(),
                request.status(),
                request.inputText(),
                SourceAssetResponse.from(inputAssets),
                retryableOf(request),
                request.createdAt().atOffset(ZoneOffset.UTC),
                entry.proposals().stream()
                        .map(proposal -> ScheduleProposalResponse.from(
                                proposal, sourceAssets.getOrDefault(proposal.id(), List.of())))
                        .toList());
    }

    /**
     * 다시 보낼 수 있는 요청인지. 앱이 상태 규칙을 스스로 다시 세우면 서버가 규칙을 고칠 때마다
     * 앱이 함께 나가야 한다.
     *
     * <p>{@code NO_SCHEDULE}은 다시 보내도 같은 답이라 여기 들지 않는다 — 그때 필요한 것은 재시도가
     * 아니라 무엇을 고쳐야 하는지다.
     */
    private static boolean retryableOf(InterpretationJob request) {
        return request.status() == InterpretationJobStatus.FAILED && request.sourceMessageId() == null;
    }

    /** 기록 전체분의 제안을 한 줄로 편다. 근거 자산을 한 번에 읽기 위한 것이다. */
    static List<ScheduleProposal> proposalsOf(List<InterpretationHistoryEntry> entries) {
        return entries.stream().flatMap(entry -> entry.proposals().stream()).toList();
    }
}
