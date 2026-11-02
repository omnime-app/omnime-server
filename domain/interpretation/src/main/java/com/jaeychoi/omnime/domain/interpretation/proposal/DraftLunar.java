package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.Optional;

/**
 * 초안의 음력 날 — 사람이 음력으로 말한 일정("엄마 생신 음력 9월 20일")이다. 확정 일정의 음력 곁 줄({@code schedule_lunar_dates})과 같은
 * 모양이고 해는 싣지 않는다(시작 시각의 날이 그 해다). 음력은 우리가 셈하지 않는다 — 시작 날을 정하는 일·첫 회차에 맞추는 일은 음력 달 자료를 든
 * 쪽({@code app:api})이 한다. 이 도메인은 그 값을 들고 다니기만 한다.
 *
 * <p>생성에서는 만들 일정의 음력 날이고(시작은 이미 그 날의 양력이다), 변경에서는 "이 음력 날로 옮기고 음력 일정으로" — 함께 오는 {@code date}가
 * 그 날의 양력이다.
 *
 * @param calendar 어느 나라 음력인가(지금은 {@code KOREAN})
 * @param month 음력 달(1~12)
 * @param day 음력 일(1~30)
 * @param leap 윤달인가
 */
public record DraftLunar(String calendar, int month, int day, boolean leap) {

    /** 받을 수 있는 모양인가 — 달력 이름이 있고 달·날이 범위 안이다. 아니면 초안이 버린다. */
    public boolean valid() {
        return calendar != null && !calendar.isBlank() && month >= 1 && month <= 12 && day >= 1 && day <= 30;
    }

    /**
     * 음력 날을 그 양력 날에서 시작하는 그 반복에 맞춘다 — 음력 달 자료를 든 쪽이 채운다. 대기 중인 새 일정 카드를 고쳐 날이 옮겨졌을 때 쓴다(확정
     * 일정의 "그대로 두는 수정이 날을 옮기면 새 날의 음력 날을 따른다"와 같다). 자료 범위 밖이면 비어 있다(양력으로 남긴다).
     */
    @FunctionalInterface
    public interface Fit {
        Optional<DraftLunar> fit(DraftLunar lunar, LocalDate day, DraftRecurrence recurrence);
    }
}
