package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

/**
 * AI 대화에서 {@code @}으로 고른 모임 중 <b>지금 모임 일정을 만들 수 있는 것</b>(내가 멤버이고 진행 중). 새 일정은 이 모임마다 제안
 * 하나가 된다 — 모임마다 멤버가 달라 함께할 멤버를 따로 고르고, 한 모임만 안 될 때 그 카드만 남는다(화면 Q7, 2026-10-22).
 *
 * <p>골랐는데 만들 수 있는 모임이 하나도 없으면({@code asked}인데 비었다) 새 일정은 개인 일정이 되지 않고 빠진다 — 사용자는 모임
 * 일정을 말했다. 남는 것이 없으면 {@code TEAM_UNAVAILABLE}로 끝난다.
 *
 * @param available 만들 수 있는 모임, 고른 차례
 * @param asked 모임을 하나라도 골랐다
 */
public record AskedTeams(List<UUID> available, boolean asked) {

    private static final AskedTeams NONE = new AskedTeams(List.of(), false);

    public AskedTeams {
        available = available == null ? List.of() : List.copyOf(available);
    }

    /** 모임을 고르지 않은 요청. */
    public static AskedTeams none() {
        return NONE;
    }
}
