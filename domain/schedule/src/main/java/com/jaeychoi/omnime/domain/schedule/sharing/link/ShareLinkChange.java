package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Duration;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 켜진 링크에서 고칠 수 있는 것. 비운 칸은 그대로 둔다. 공유 버튼이 링크를 기본값으로 곧바로 만들므로 만들 때 고르는 것은 전부 여기서
 * 고친다(2026-09-26 결정).
 *
 * @param role 비어 있으면 그대로
 * @param label 비어 있으면 그대로, 빈 글이면 이름을 지운다
 * @param hidden 비어 있으면 그대로, 빈 목록이면 전부 보여 준다
 * @param seats 비어 있으면 그대로. 이 링크로 이미 들어온 사람보다 적을 수 없다
 * @param allSeats 참이면 인원 제한을 풀어 일정 한도까지 받는다. {@code seats}와 함께 주지 않는다
 * @param duration 비어 있으면 그대로. 주면 <b>지금부터 다시 센다</b>
 * @param untilRevoked 참이면 끄기 전까지 켜 둔다. {@code duration}과 함께 주지 않는다
 */
public record ShareLinkChange(
        ScheduleRole role,
        String label,
        HiddenFields hidden,
        Integer seats,
        boolean allSeats,
        Duration duration,
        boolean untilRevoked) {

    public ShareLinkChange(ScheduleRole role, String label, HiddenFields hidden) {
        this(role, label, hidden, null, false, null, false);
    }

    public static ShareLinkChange role(ScheduleRole role) {
        return new ShareLinkChange(role, null, null);
    }
}
