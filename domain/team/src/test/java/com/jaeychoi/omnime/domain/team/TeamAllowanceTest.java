package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 모임 수 "제한 없음"은 int 최댓값이다(Plus, 2026-10-28) — 세는 쪽을 그대로 둔 채 한도에 닿지 않아야 한다. */
class TeamAllowanceTest {

    @Test
    void anUnlimitedAllowanceNeverRunsOutOfTeams() {
        TeamAllowance unlimited = new TeamAllowance(Integer.MAX_VALUE, 10);

        assertThatCode(() -> unlimited.requireRoomForAnotherTeam(10_000)).doesNotThrowAnyException();
    }

    @Test
    void aLimitedAllowanceStopsAtItsNumber() {
        TeamAllowance free = new TeamAllowance(5, 10);

        assertThatCode(() -> free.requireRoomForAnotherTeam(4)).doesNotThrowAnyException();
        assertThatThrownBy(() -> free.requireRoomForAnotherTeam(5)).isInstanceOf(PlanLimitExceededException.class);
    }
}
