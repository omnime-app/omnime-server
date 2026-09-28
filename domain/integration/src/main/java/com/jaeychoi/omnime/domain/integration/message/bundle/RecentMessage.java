package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Instant;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 방에서 최근에 오간 말 하나 — <b>관문에서 떨어진 것까지</b>. 방마다 마지막 몇 개({@code context-messages})만, 하루
 * ({@code context-retention})만 잠깐 들고 있다가 묶음이 열릴 때 그 앞의 문맥으로 붙는다.
 *
 * <p>떨어진 것까지 드는 이유는 짧은 답이다. "그럼 금요일?"은 일정 얘기와 가깝지 않아 관문에서 떨어지기 쉽지만, 다음 묶음의
 * "그걸로 하죠"를 풀려면 그 말이 있어야 한다. <b>DB에는 한 줄도 닿지 않는다</b> — 관문에서 떨어진 말을 저장하지 않는다는 수신
 * 경로의 원칙이 그대로다.
 *
 * <p>{@code speakerKey}는 같은 사람인지만 견줄 수 있는 값이다. 제공자의 사용자 id가 아니다 — 저장소가 그 값을 바꿔 든다.
 */
public record RecentMessage(String speakerKey, String text, Instant occurredAt) {

    public static RecentMessage of(ScreeningCandidate candidate) {
        return new RecentMessage(candidate.roomSpeaker().externalAuthorId(), candidate.text(), candidate.occurredAt());
    }
}
