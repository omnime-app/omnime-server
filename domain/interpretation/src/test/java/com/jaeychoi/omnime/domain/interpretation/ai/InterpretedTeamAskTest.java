package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 모임 일정의 "신청 받기"는 말하지 않으면 켬이다 — 앱의 새 모임 일정 기본값과 같다(2026-10-28 점검 E). */
class InterpretedTeamAskTest {

    @Test
    void applyIsOnUnlessTheUserTurnedItOff() {
        assertThat(InterpretedTeamAsk.none().settingsFor(List.of(), "PLAIN").applyOpen())
                .isTrue();
        assertThat(new InterpretedTeamAsk(List.of(), false, null)
                        .settingsFor(List.of(), "PLAIN")
                        .applyOpen())
                .isFalse();
    }
}
