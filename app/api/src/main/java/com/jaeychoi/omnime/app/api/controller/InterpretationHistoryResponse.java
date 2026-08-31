package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;

/**
 * 기록 한 줄 — AI에 보낸 요청 하나와 그 결과 요약.
 *
 * <p>{@code inputSource}는 열린 키다. 직접 입력이면 모달리티 이름({@code text} {@code image})이고,
 * 연동에서 왔으면 제공자 키({@code slack} …)다. 앱이 모르는 키가 올 수 있으므로 문자열로 내려보낸다 —
 * 제공자가 늘 때마다 앱이 먼저 나가야 한다면 그건 계약이 잘못된 것이다.
 *
 * <p><b>제안 본문은 싣지 않는다.</b> 목록이 보여주는 것은 근거({@code inputText} {@code inputAssets})와
 * "일정 몇 건"({@code scheduleCount})까지이고, 무엇이 만들어졌는지는 사용자가 그 요청을 열었을 때
 * {@code GET /v1/interpretation-jobs/{id}/proposals}로 따로 가져간다. 열어 보지도 않을 것을 페이지마다
 * 실어 보내면 상세로 나눈 의미가 없다.
 *
 * <p>{@code inputAssets}는 그 요청이 올린 사진이다. 제안이 아니라 요청에 달려 있어, 일정을 찾지 못한
 * 요청에서도 무엇을 올렸는지 보인다. 읽기 주소는 없다 — 앱이 실제로 그릴 때 따로 받아 간다.
 */
public record InterpretationHistoryResponse(
        UUID requestId,
        String inputSource,
        InterpretationJobStatus status,
        String inputText,
        List<SourceAssetResponse> inputAssets,
        boolean retryable,
        long scheduleCount,
        OffsetDateTime requestedAt) {

    static InterpretationHistoryResponse from(InterpretationHistoryEntry entry, List<Asset> inputAssets) {
        InterpretationJob request = entry.request();
        return new InterpretationHistoryResponse(
                request.id(),
                request.inputSource(),
                request.status(),
                request.inputText(),
                SourceAssetResponse.from(inputAssets),
                retryableOf(request),
                entry.scheduleCount(),
                request.createdAt().atOffset(ZoneOffset.UTC));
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
}
