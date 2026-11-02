package com.jaeychoi.omnime.domain.admin.inbox;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 처리함 한 장을 읽는 조건. 상태는 늘 한 칸({@link InboxView}) 안에서 고른다 — 열린 건과 닫힌 건은 차례가 반대라 한 장에 섞지 않는다.
 *
 * @param states 고를 상태(한 칸 안). 저장소는 이 값을 색인 조건에 그대로 쓴다
 * @param oldestFirst 만든 때 오름(열린 칸)인가
 * @param kind {@code INQUIRY}·{@code REPORT}. 비면 둘 다
 * @param cursor 앞 장이 준 커서. 비거나 읽을 수 없으면 첫 장
 * @param limit 한 장의 줄 수(상한을 씌운 값)
 * @param now 지금. 운영 채널에 "올리는 중"인지 가르는 기준이 된다
 * @param postingGrace 집은 지 이만큼 지나도 메시지 자리가 없으면 못 올린 것으로 본다
 * @param autoReplyFollowUp 자동 답 뒤 이 시간 안에 같은 회원이 또 문의하면 "자동 답 검토 필요"
 */
public record InboxQuery(
        List<String> states,
        boolean oldestFirst,
        String kind,
        String cursor,
        int limit,
        Instant now,
        Duration postingGrace,
        Duration autoReplyFollowUp) {

    public InboxQuery {
        states = List.copyOf(states);
    }
}
