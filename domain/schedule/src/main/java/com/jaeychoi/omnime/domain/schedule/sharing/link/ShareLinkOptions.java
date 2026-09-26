package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Duration;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 설정의 "＋ 새 링크"가 고르는 것. 비운 칸은 공유 버튼의 기본값과 같다 — 보기만 · 첫 기간 · 남은 자리 전부 · 이름 없음 · 전부
 * 보여 줌.
 *
 * @param role 비어 있으면 보기만 가능
 * @param duration 비어 있으면 기본 기간. {@code untilRevoked}와 함께 줄 수 없다
 * @param untilRevoked 끄기 전까지 켜 둔다
 * @param seats 이 링크로 들어올 수 있는 사람 수. 비어 있으면 일정 한도까지
 * @param label 보낸 곳의 이름. 앞뒤 공백을 떼고, 비었으면 이름 없음
 * @param hidden 이 링크로 들어온 사람에게 가릴 칸
 */
public record ShareLinkOptions(
        ScheduleRole role, Duration duration, boolean untilRevoked, Integer seats, String label, HiddenFields hidden) {

    public ShareLinkOptions {
        hidden = hidden == null ? HiddenFields.none() : hidden;
    }

    /** 권한과 기간만 고른 링크(옛 앱). */
    public static ShareLinkOptions of(ScheduleRole role, Duration duration) {
        return new ShareLinkOptions(role, duration, false, null, null, HiddenFields.none());
    }
}
