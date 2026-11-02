package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.UUID;

/**
 * 문의·신고 처리 큐의 한 줄 — 에이전트가 분류·조사하고 있거나, 운영 채널에 아직 올리지 않은 건. 글(판단 까닭·초안)은 싣지 않는다. 내용은 처리함의
 * 상세에서 본다.
 *
 * @param lane {@link Lane}
 * @param state {@code TRIAGING}·{@code INVESTIGATING}·{@code AWAITING}
 * @param ownerId 문의한 회원·처음 신고한 회원
 * @param triageStartedAt 분류 작업이 마지막으로 집은 때
 * @param investigationStartedAt 조사 작업이 집은 때
 */
public record QueuedSupportCase(
        UUID id,
        Lane lane,
        String kind,
        String state,
        String topic,
        UUID ownerId,
        Instant createdAt,
        Instant triageStartedAt,
        int triageAttempts,
        Instant investigationStartedAt) {

    /** 어느 줄에 서 있나. 상태판의 "문의·신고" 레인 칸과 같다. */
    public enum Lane {
        /** 분류 에이전트를 기다린다. */
        TRIAGING,
        /** 조사 에이전트를 기다린다. */
        INVESTIGATING,
        /** 운영자의 버튼을 기다리는데 운영 채널에 아직 올리지 않았다. */
        UNPOSTED
    }
}
