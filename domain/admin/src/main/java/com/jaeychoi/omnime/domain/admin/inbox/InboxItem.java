package com.jaeychoi.omnime.domain.admin.inbox;

import java.time.Instant;
import java.util.UUID;

/**
 * 처리함의 한 줄 — 문의 건이든 신고 건이든 운영 건({@code support_cases}) 하나다. <b>글이 없다</b>: 문의 제목·본문, Omni의 판단 까닭, 초안,
 * 신고 대상의 이름은 싣지 않는다. 내용은 줄을 눌러 상세(문의 상세·신고 상세와 그 운영 건)에서 본다 — 그 조회가 감사 로그를 남긴다.
 *
 * <p>값의 이름은 {@code domain:support}·{@code domain:inquiry}의 열거 그대로다.
 *
 * @param kind {@code INQUIRY}·{@code REPORT}
 * @param state 운영 건 상태 — 열린 것 {@code TRIAGING}·{@code AWAITING}·{@code DECIDING}·{@code INVESTIGATING}, 닫힌 것
 *     {@code AUTO_REPLIED}·{@code CONFIRMED}·{@code DISMISSED}
 * @param topic 분류 결과({@code CaseTopic})
 * @param ownerId 문의한 회원 · 처음 신고한 회원
 * @param inquiryId 문의 건이면 그 문의(문의 상세로 넘어간다)
 * @param inquiryCategory 문의 건이면 사용자가 고른 종류
 * @param targetType 신고 건이면 대상의 종류
 * @param targetId 신고 건이면 대상
 * @param pendingReports 신고 건이면 그 대상에 지금 처리 대기인 신고 수
 * @param reportId 신고 건이고 처리 대기 신고가 있으면 그중 가장 오래된 것 — 콘솔이 신고 상세로 바로 간다. 없으면 비어 있다
 * @param answeredVia 답한 길 — {@code CONSOLE}·{@code OPS}·{@code AUTO}. 답한 문의에만 있다. 신고는 콘솔·운영 채널 어디서 처리했는지 남기지
 *     않아 비어 있다
 * @param decision 운영자가 누른 마무리 버튼({@code CONFIRM}·{@code DISMISS}·{@code REPLY}). 자동 답이나 열린 건이면 비어 있다
 * @param opsPost 운영 채널에 올렸나
 * @param autoReplyNeedsReview "자동 답 검토 필요" — 자동으로 답한 뒤 같은 회원이 정해진 시간 안에 문의를 또 했다. 문의는 답 한 번으로 닫히므로
 *     고쳐 보낼 길은 없고 표시만 한다
 * @param closedAt 닫힌 건이면 닫힌 때(버튼을 누른 때, 자동 답이면 답한 때)
 * @param waitedSeconds 기다린 시간 — 열린 건은 지금까지, 닫힌 건은 닫힐 때까지
 */
public record InboxItem(
        UUID caseId,
        String kind,
        String state,
        String topic,
        UUID ownerId,
        UUID inquiryId,
        String inquiryCategory,
        String targetType,
        UUID targetId,
        Integer pendingReports,
        UUID reportId,
        String answeredVia,
        String decision,
        OpsPost opsPost,
        boolean autoReplyNeedsReview,
        Instant createdAt,
        Instant updatedAt,
        Instant closedAt,
        long waitedSeconds) {

    /** 운영 채널(메신저) 게시. 한 건은 한 번만 올린다 — 실패해도 다시 올리지 않으므로 콘솔이 못 올린 건을 보여 줘야 한다. */
    public enum OpsPost {
        /** 아직 올리려 하지 않았다(분류 중이거나, 올리지 않는 건). */
        NOT_ATTEMPTED,
        /** 올리는 중이다. 집은 지 얼마 안 됐다. */
        POSTING,
        /** 올렸다. */
        POSTED,
        /** 올리려 했는데 메시지 자리가 남지 않았다 — 운영 채널에서는 이 건이 보이지 않는다. */
        FAILED
    }

    /** 기다린 시간을 채운 줄. 저장소는 시각까지만 읽고 셈은 여기서 한다. */
    InboxItem waitedUntil(Instant now) {
        Instant end = closedAt == null ? now : closedAt;
        long seconds = Math.max(0, end.getEpochSecond() - createdAt.getEpochSecond());
        return new InboxItem(
                caseId,
                kind,
                state,
                topic,
                ownerId,
                inquiryId,
                inquiryCategory,
                targetType,
                targetId,
                pendingReports,
                reportId,
                answeredVia,
                decision,
                opsPost,
                autoReplyNeedsReview,
                createdAt,
                updatedAt,
                closedAt,
                seconds);
    }
}
