package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 대화의 글이 나에게 온 참여 요청에 대한 답인가(설계 plan/2026-10-23/ai-team-actions-server-step1 4절). 답이면 만들기·고치기 길로
 * 가지 않고 답 카드가 된다. 열린 요청이 없으면 묻지 않는다 — 그 사람의 요청은 지금과 글자 하나 다르지 않다.
 */
@FunctionalInterface
public interface InviteReplies {

    InviteReplies NONE = (userId, message, now, automatic) -> Optional.empty();

    /** 답이 아니거나 묻지 못했으면 비어 있다(지금 길로 간다). */
    Optional<Reply> read(UUID userId, String message, ZonedDateTime now, boolean automatic);

    /**
     * @param answered 대상이 정해진 요청마다 답(카드마다 하나). 비어 있으면 어느 요청인지 정하지 못했다 — {@code candidates}로 고르기 카드
     * @param candidates 고르기 카드의 후보(열린 요청 전부)
     * @param candidateAnswer 고르기 카드에 미리 고를 답 — 후보마다 읽은 답이 모두 같고 확신할 때만
     * @param trace 무엇을 묻고 무엇을 받았는지(제안의 기록)
     */
    record Reply(
            List<Answered> answered,
            List<OpenInvites.Invite> candidates,
            String candidateAnswer,
            double confidence,
            String version,
            String model,
            String trace) {}

    /** @param answer {@code JOIN}·{@code DECLINE}, 확신하지 못했으면 비어 있다(카드가 두 버튼을 다 둔다) */
    record Answered(OpenInvites.Invite invite, String answer) {}
}
