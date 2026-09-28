package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;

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
        /**
         * 무엇을 부탁한 요청인지.
         *
         * <p><b>이 값이 없으면 기록이 한 가지 일만 말한다.</b> 메모를 하위 작업으로 나눠 달라고
         * 부탁한 줄에도 "일정을 찾았어요"가 뜨고, 무엇이 만들어졌는지 여는 화면도 "찾은 일정"이라고
         * 적는다. 부탁한 것과 받은 것이 어긋나면 사용자는 엉뚱한 것이 만들어진 줄 안다.
         *
         * <p>옛 행에는 이 칸이 비어 있고 그것들은 전부 {@code INTERPRET}이다.
         */
        InterpretationPurpose purpose,
        InterpretationJobStatus status,
        /** 빈손으로 끝난 이유. 안내 문구는 이 값을 보고 클라이언트가 만든다. 성공한 요청에는 없다. */
        InterpretationFailureReason failureReason,
        /** 사용자가 보낸 입력. 다시 보내며 덧붙인 한 줄은 {@code hint}로 갈라 둔다. */
        String inputText,
        /** 다시 보내며 덧붙인 한 줄. 처음 보낸 요청에는 없다. */
        String hint,
        List<SourceAssetResponse> inputAssets,
        boolean retryable,
        UUID retriedFromRequestId,
        long scheduleCount,
        OffsetDateTime requestedAt,
        /**
         * 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다. 메모 없이 보낸 요청은 빈 배열이다. {@code inputText}는 직접 적은 글만이라
         * 메모만 보낸 요청에서는 비어 있다.
         */
        List<InterpretationMemoResponse> memos) {

    static InterpretationHistoryResponse from(InterpretationHistoryEntry entry, List<Asset> inputAssets) {
        InterpretationJob request = entry.request();
        return new InterpretationHistoryResponse(
                request.id(),
                request.inputSource(),
                request.purpose(),
                request.status(),
                request.failureReason(),
                UserCorrection.split(request.inputText()).input(),
                UserCorrection.split(request.inputText()).hint(),
                SourceAssetResponse.from(inputAssets),
                retryableOf(entry),
                request.retriedFromJobId(),
                entry.scheduleCount(),
                request.createdAt().atOffset(ZoneOffset.UTC),
                InterpretationMemoResponse.from(request.inputMemos()));
    }

    /**
     * 다시 보낼 수 있는 요청인지. 끝난 요청이면 결과와 무관하게 참이다 — 실패보다 흔한 경우가 AI가
     * 무언가를 찾긴 했는데 사용자가 의도한 일정이 아닌 것이고, 그때도 다시 보낼 수 있어야 한다.
     *
     * <p>단 요청 하나당 한 번뿐이고, 재시도로 생긴 요청은 다시 보내지 못한다. 두 규칙이 함께 있어야
     * 재시도가 사슬로 늘어나지 않는다.
     *
     * <p>앱이 상태 규칙을 스스로 다시 세우면 서버가 규칙을 고칠 때마다 앱이 함께 나가야 하므로,
     * 판정은 여기서 한 번만 한다.
     */
    private static boolean retryableOf(InterpretationHistoryEntry entry) {
        InterpretationJob request = entry.request();
        return request.status().terminal() && request.retriedFromJobId() == null && !entry.alreadyRetried();
    }
}
