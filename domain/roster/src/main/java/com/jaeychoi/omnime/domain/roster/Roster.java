package com.jaeychoi.omnime.domain.roster;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 근무표 하나. 날짜는 시간대 없는 날짜다 — 근무 시간대의 시각도 그 날짜에 붙는 벽시계 시각이다.
 *
 * <p><b>규칙은 고를 때 복사한다</b>({@link #rules}). 틀을 고쳐도 이미 만든 근무표는 그대로다. {@link #templateId}는 출처만 적는다. 짝은
 * 근무 멤버 번호로 옮겨 담는다 — 근무표의 짝은 그 근무표의 근무 멤버끼리다({@link com.jaeychoi.omnime.domain.roster.rules.Pair}).
 *
 * <p><b>배정은 게시본과 다듬기 둘이다.</b> 다듬기는 모임장이 고치는 작업물이고, 게시하면 게시본이 다듬기와 같아진다. 게시 번호
 * ({@link #publishedRevision})는 게시할 때마다 오르는 번호일 뿐이다 — 알림 열쇠와 바꾸기의 반영 번호가 쓴다. 저장소 쪽 문은 지금도 차수
 * 번호로 판을 고른다: {@link #draftRevision()}({@code publishedRevision + 1})이 다듬기, {@code publishedRevision}이 게시본이다.
 * "무엇이 바뀌었나"는 게시본과 다듬기의 차이다.
 *
 * @param requestDeadline 신청 마감. 신청 받기에서만 있다
 * @param timezone 근무 시각(벽시계)을 일정의 순간으로 바꾸는 시간대. 신청 받기는 만들 때(마감을 첫날 0시와 견주려고), 직접 배정은 만들 때
 *     보냈으면 그때, 아니면 처음 게시할 때 정하고 바꾸지 않는다. 정하기 전에는 비어 있다
 * @param details 장소·메모·미리 알림 — 근무 일정에 그대로 실린다. 언제든 고칠 수 있고 다음 게시에 앞으로 근무로 간다
 * @param appliedReminders 마지막 게시가 근무 일정에 적은 미리 알림. 게시 전에는 비어 있다({@code null}). 미리 알림은 멤버가 자기 근무에서
 *     바꿀 수 있어, 근무표의 미리 알림이 이것과 달라졌을 때만 다음 게시가 앞으로 근무의 미리 알림을 덮는다
 * @param draftVersion 다듬기 번호 — 다듬기 칸이 바뀔 때마다 저장소가 1씩 올린다. 빈 칸만 채우기가 "그사이 다듬기가 바뀌었나"를 이 번호로
 *     본다(고쳤다가 똑같이 되돌려도 바뀐 것이다)
 */
public record Roster(
        UUID id,
        UUID teamId,
        String title,
        LocalDate startDate,
        LocalDate endDate,
        RosterMode mode,
        RosterStatus status,
        Instant requestDeadline,
        RuleBook rules,
        UUID templateId,
        int publishedRevision,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt,
        ZoneId timezone,
        RosterDetails details,
        List<Integer> appliedReminders,
        int draftVersion) {

    public Roster {
        details = details == null ? RosterDetails.none() : details;
        appliedReminders = appliedReminders == null ? null : List.copyOf(appliedReminders);
    }

    public static final int MAX_TITLE_LENGTH = 50;

    /**
     * 새 근무표 — 만드는 중(DRAFT)에서 시작한다.
     *
     * @throws InvalidRosterException 이름·기간이 규칙에 맞지 않는다
     */
    public static Roster create(
            UUID teamId,
            UUID createdBy,
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            Instant requestDeadline,
            RuleBook rules,
            UUID templateId,
            RosterLimits limits,
            RosterDetails details,
            ZoneId timezone,
            Instant now) {
        String name = titleOf(title);
        if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
            throw new InvalidRosterException(Reason.PERIOD_ORDER, "roster period ends before it starts");
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (days > limits.maxPeriodDays()) {
            throw new InvalidRosterException(
                    Reason.PERIOD_TOO_LONG,
                    "roster period is longer than " + limits.maxPeriodDays() + " days",
                    limits.maxPeriodDays());
        }
        if (mode == RosterMode.DIRECT && requestDeadline != null) {
            throw new InvalidRosterException(
                    Reason.REQUEST_DEADLINE_NOT_ALLOWED, "a direct roster takes no request deadline");
        }
        if (mode == RosterMode.REQUESTS) {
            if (timezone == null) {
                throw new InvalidRosterException(Reason.TIMEZONE_REQUIRED, "a requests roster needs a timezone");
            }
            requireDeadline(requestDeadline, startDate, timezone, now);
        }
        return new Roster(
                UuidV7.generate(),
                teamId,
                name,
                startDate,
                endDate,
                mode,
                RosterStatus.DRAFT,
                requestDeadline,
                rules,
                templateId,
                0,
                createdBy,
                now,
                now,
                timezone,
                details,
                null,
                0);
    }

    /**
     * 신청 마감이 맞는지 — 지금보다 뒤이고 근무표 첫날 0시(근무표 시간대)보다 앞이다. 앱이 막아도 서버가 다시 본다.
     *
     * @throws InvalidRosterException 비었거나 범위 밖이다({@code ROSTER_INVALID_DEADLINE})
     */
    public static void requireDeadline(Instant deadline, LocalDate startDate, ZoneId zone, Instant now) {
        if (deadline == null
                || !deadline.isAfter(now)
                || !deadline.isBefore(startDate.atStartOfDay(zone).toInstant())) {
            throw new InvalidRosterException(
                    Reason.INVALID_DEADLINE, "the request deadline must be after now and before the first day");
        }
    }

    /**
     * 앱이 보낸 시간대(IANA). 비었으면 비어 있다.
     *
     * @throws InvalidRosterException 모르는 시간대다
     */
    public static ZoneId zoneOf(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return null;
        }
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new InvalidRosterException(Reason.INVALID_TIMEZONE, "unknown timezone");
        }
    }

    /** 신청을 받는 중인가 — 신청 받기 상태이고 마감 전이다. */
    public boolean acceptingRequests(Instant now) {
        return status == RosterStatus.REQUESTING && requestDeadline != null && now.isBefore(requestDeadline);
    }

    public Roster withRequestDeadline(Instant deadline, Instant now) {
        return new Roster(
                id,
                teamId,
                title,
                startDate,
                endDate,
                mode,
                status,
                deadline,
                rules,
                templateId,
                publishedRevision,
                createdBy,
                createdAt,
                now,
                timezone,
                details,
                appliedReminders,
                draftVersion);
    }

    /** @throws InvalidRosterException 비었거나 50자를 넘는다 */
    public static String titleOf(String title) {
        String name = title == null ? "" : title.strip();
        if (name.isEmpty()) {
            throw new InvalidRosterException(Reason.TITLE_BLANK, "roster title is blank");
        }
        if (name.codePointCount(0, name.length()) > MAX_TITLE_LENGTH) {
            throw new InvalidRosterException(Reason.TITLE_TOO_LONG, "roster title is too long");
        }
        return name;
    }

    public int days() {
        return (int) ChronoUnit.DAYS.between(startDate, endDate) + 1;
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    /** 다듬기가 쓰는 revision. */
    public int draftRevision() {
        return publishedRevision + 1;
    }

    /** 게시된 적이 있나. 게시된 근무표는 그 근무할 멤버도 본다. */
    public boolean isPublished() {
        return publishedRevision > 0;
    }

    /**
     * 바꿀 수 있는 첫날 — 게시된 적이 있으면 근무표 시간대의 오늘(그 전 날은 지난날이라 잠긴다, 사용자 10-30 "지난날은 수정되면 안 된다"), 아니면
     * 첫날. 오늘은 아직 바꿀 수 있다. 기간이 다 지났으면 마지막 날 다음 날이다(바꿀 날이 없다).
     */
    public LocalDate firstChangeableDay(Instant now) {
        if (!isPublished()) {
            return startDate;
        }
        LocalDate today = LocalDate.ofInstant(now, timezone);
        if (today.isBefore(startDate)) {
            return startDate;
        }
        return today.isAfter(endDate) ? endDate.plusDays(1) : today;
    }

    /** 잠긴 지난날인가 — {@link #firstChangeableDay}보다 앞선 날. 게시 전에는 지난날이 없다. */
    public boolean isPastDay(LocalDate date, Instant now) {
        return date.isBefore(firstChangeableDay(now));
    }

    /** @throws RosterStateException 잠긴 지난날이다({@code DAY_PASSED}) */
    public void requireNotPast(LocalDate date, Instant now) {
        if (isPastDay(date, now)) {
            throw new RosterStateException(id, status, RosterStateException.Reason.DAY_PASSED);
        }
    }

    public Roster withStatus(RosterStatus next, Instant now) {
        return new Roster(
                id,
                teamId,
                title,
                startDate,
                endDate,
                mode,
                next,
                requestDeadline,
                rules,
                templateId,
                publishedRevision,
                createdBy,
                createdAt,
                now,
                timezone,
                details,
                appliedReminders,
                draftVersion);
    }

    /** 규칙을 바꾼 근무표 — 근무표의 짝을 근무 멤버 번호로 옮겨 담을 때(만들기·짝 바꾸기). */
    public Roster withRules(RuleBook newRules) {
        return new Roster(
                id,
                teamId,
                title,
                startDate,
                endDate,
                mode,
                status,
                requestDeadline,
                newRules,
                templateId,
                publishedRevision,
                createdBy,
                createdAt,
                updatedAt,
                timezone,
                details,
                appliedReminders,
                draftVersion);
    }

    /** 이름·장소·메모·미리 알림을 바꾼 근무표. */
    public Roster withTitleAndDetails(String newTitle, RosterDetails newDetails, Instant now) {
        return new Roster(
                id,
                teamId,
                newTitle,
                startDate,
                endDate,
                mode,
                status,
                requestDeadline,
                rules,
                templateId,
                publishedRevision,
                createdBy,
                createdAt,
                now,
                timezone,
                newDetails,
                appliedReminders,
                draftVersion);
    }

    /** 다음 게시가 앞으로 근무의 미리 알림을 근무표 값으로 덮어야 하나 — 처음 게시이거나 근무표의 미리 알림이 바뀌었다. */
    public boolean remindersChangedSincePublish() {
        return appliedReminders == null || !appliedReminders.equals(details.reminderMinutesBefore());
    }
}
