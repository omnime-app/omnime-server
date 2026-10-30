package com.jaeychoi.omnime.domain.roster;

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
 * <p><b>규칙은 고를 때 복사한다</b>({@link #rules}). 틀을 고쳐도 이미 만든 근무표는 그대로다. {@link #templateId}는 출처만 적는다.
 *
 * <p><b>배정은 revision에 쓴다.</b> 다듬기는 늘 {@link #draftRevision()}({@code publishedRevision + 1})에 쓰고, 게시하면 그
 * revision이 올라간다. 그래서 "무엇이 바뀌었나"가 두 revision의 차이가 된다.
 *
 * @param requestDeadline 신청 마감. 신청 받기에서만 있다
 * @param timezone 근무 시각(벽시계)을 일정의 순간으로 바꾸는 시간대. 처음 게시할 때 정하고 바꾸지 않는다. 게시 전에는 비어 있다
 * @param details 장소·메모·미리 알림 — 근무 일정에 그대로 실린다. 언제든 고칠 수 있고 다음 게시에 앞으로 근무로 간다
 * @param appliedReminders 마지막 게시가 근무 일정에 적은 미리 알림. 게시 전에는 비어 있다({@code null}). 미리 알림은 멤버가 자기 근무에서
 *     바꿀 수 있어, 근무표의 미리 알림이 이것과 달라졌을 때만 다음 게시가 앞으로 근무의 미리 알림을 덮는다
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
        List<Integer> appliedReminders) {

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
                null,
                details,
                null);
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
                appliedReminders);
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
                appliedReminders);
    }

    /** 다음 게시가 앞으로 근무의 미리 알림을 근무표 값으로 덮어야 하나 — 처음 게시이거나 근무표의 미리 알림이 바뀌었다. */
    public boolean remindersChangedSincePublish() {
        return appliedReminders == null || !appliedReminders.equals(details.reminderMinutesBefore());
    }
}
