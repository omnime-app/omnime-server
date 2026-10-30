package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
import java.util.UUID;

/**
 * 대신할 사람 찾기의 물은 사람 하나(roster_swap_invitees) — 물을 때의 후보를 그대로 적어 둔다. 뒤에 후보가 바뀌어도 누구에게 물었는지 남는다(근무
 * 바꾸기 서버 설계 2·5절).
 *
 * @param answeredAt "어려워요"라고 답한 때. 아직이면 비어 있다
 */
public record SwapInvitee(UUID userId, Answer answer, Instant answeredAt) {

    public enum Answer {
        /** 아직 답하지 않았다 — "아직". */
        NONE,
        /** "어려워요". */
        DECLINED
    }

    public static SwapInvitee asked(UUID userId) {
        return new SwapInvitee(userId, Answer.NONE, null);
    }

    public boolean declined() {
        return answer == Answer.DECLINED;
    }
}
