package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Duration;
import java.util.List;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 한 소유자에게 허락된 공유의 상한. 요금제가 정하지만 이 도메인은 요금제를 모른다 — {@code app:api}가 요금제에서 꺼내 넘긴다.
 * 받는 사람의 요금제는 보지 않는다.
 *
 * <p>허락되지 않은 옵션은 402({@code SHARE_OPTION_LIMIT})다. 앱은 공유 화면의 한도에 실린 목록으로만 그리므로, 이것을 받는 것은
 * 옛 화면이거나 그 사이 요금제가 바뀐 때뿐이다.
 *
 * @param sharedSchedules 동시에 공유 중일 수 있는 일정 수(함께하는 사람이나 켜진 링크가 있는 일정)
 * @param membersPerSchedule 일정 하나에 함께할 수 있는 사람 수(소유자 제외)
 * @param shareDurations 공유(QR·링크)를 만들 때 고를 수 있는 기간. 첫 값이 기본이다
 * @param activeSharePerSchedule 일정 하나에 동시에 켜 둘 수 있는 공유(QR·링크) 수
 * @param shareRoles 링크가 내어 줄 수 있는 자리. 보기만(VIEWER)은 늘 있다 — 공유 버튼의 기본값이다
 * @param hideFields 링크마다 가릴 칸(메모·장소·하위 작업)을 고를 수 있는가
 * @param untilRevoked 끄기 전까지 켜 두는 링크를 만들 수 있는가
 */
public record SharingAllowance(
        int sharedSchedules,
        int membersPerSchedule,
        List<Duration> shareDurations,
        int activeSharePerSchedule,
        List<ScheduleRole> shareRoles,
        boolean hideFields,
        boolean untilRevoked) {

    public SharingAllowance {
        shareDurations = List.copyOf(shareDurations);
        if (shareDurations.isEmpty()) {
            throw new IllegalArgumentException("at least one link duration is required");
        }
        shareRoles = List.copyOf(shareRoles);
        if (!shareRoles.contains(ScheduleRole.VIEWER)) {
            throw new IllegalArgumentException("a link must always be able to hand out view-only places");
        }
        if (shareRoles.contains(ScheduleRole.OWNER)) {
            throw new IllegalArgumentException("a link cannot hand out the owner's place");
        }
    }

    /** 무료와 같은 옵션 — 보기만·편집, 가림·무기한 없음. */
    public SharingAllowance(
            int sharedSchedules, int membersPerSchedule, List<Duration> shareDurations, int activeSharePerSchedule) {
        this(
                sharedSchedules,
                membersPerSchedule,
                shareDurations,
                activeSharePerSchedule,
                List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR),
                false,
                false);
    }

    public Duration defaultDuration() {
        return shareDurations.getFirst();
    }

    /** @throws PlanLimitExceededException 링크나 사람에게 줄 수 없는 자리다(402) */
    public void requireRole(ScheduleRole role) {
        if (!shareRoles.contains(role)) {
            throw new PlanLimitExceededException(PlanLimit.SHARE_OPTION_LIMIT, "지금은 이 권한으로 공유할 수 없어요.");
        }
    }

    /** @throws PlanLimitExceededException 가릴 칸을 고를 수 없다(402) */
    public void requireHidden(HiddenFields hidden) {
        if (!hidden.isEmpty() && !hideFields) {
            throw new PlanLimitExceededException(PlanLimit.SHARE_OPTION_LIMIT, "지금은 보여 줄 것을 고를 수 없어요.");
        }
    }

    /** @throws PlanLimitExceededException 끄기 전까지 켜 두는 링크를 만들 수 없다(402) */
    public void requireUntilRevoked() {
        if (!untilRevoked) {
            throw new PlanLimitExceededException(PlanLimit.SHARE_OPTION_LIMIT, "지금은 끄기 전까지 켜 두는 링크를 만들 수 없어요.");
        }
    }
}
