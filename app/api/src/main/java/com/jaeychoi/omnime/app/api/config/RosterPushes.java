package com.jaeychoi.omnime.app.api.config;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted;
import com.jaeychoi.omnime.domain.roster.publish.RosterMemberLeft;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.ShiftDayChange;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 근무표 알림(근무표 서버 설계 6절, 화면 5·6절의 문구 그대로). 갈래는 {@link NotificationCategory#TEAM}이고 제목은 모임 이름이다
 * ({@link TeamSchedulePushes}와 같다). 모임 이름은 모임 창구가 풀어 준 글({@link TeamDirectory#cardsOf})을 쓴다 — 모임 일정 알림과 같은 길.
 *
 * <ul>
 *   <li>올라왔어요 — "카페팀 12월 근무표가 올라왔어요. 내 근무는 20일이에요." 근무가 없으면 앞 문장만.
 *   <li>바뀌었어요 — 하루면 "카페팀 근무가 바뀌었어요. 12월 12일(토) 오픈 → 마감", 여러 날이면 "카페팀 근무 3개가 바뀌었어요." 쉬는 날은
 *       "쉬는 날"이다.
 *   <li>빠졌어요 — "카페팀 12월 근무표에서 빠졌어요. 배정된 근무가 캘린더에서 사라져요."
 *   <li>모임장에게, 멤버가 모임을 떠나 빈 근무가 생겼어요 — "카페팀 12월 근무표: 민지님이 모임을 나가 빈 근무 3개가 생겼어요."
 *   <li>임시 멤버를 회원으로 전환해 근무가 추가됐어요 — "‘카페팀’ 12월 근무표에 내 근무 9개가 추가됐어요." 여는 곳은 올라왔어요와 같다(같은
 *       {@code type}) — 앱이 이미 아는 갈래로 근무표를 연다. 열쇠는 {@link NotificationKey#rosterConverted}(근무표 × 근무 멤버).
 * </ul>
 *
 * <p><b>한 사람에게 한 revision에 한 통</b> — 열쇠는 {@link NotificationKey#roster}이고, 빠졌어요는 따로
 * {@link NotificationKey#rosterRemoved}다(같은 revision의 올라왔어요를 막지 않게). 재전송 큐는 없다. 커밋된 뒤에만 보낸다.
 *
 * <p><b>차단 관계를 보지 않는다</b>(2026-10-30 "공과 사는 구분") — 근무는 일이라 시스템 알림으로 보낸다. 대신 멤버에게 가는 문구는 받는 사람
 * 자신의 근무만 말해 다른 멤버를 싣지 않는다. 근무표·모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다. 보내다 실패해도 게시는 그대로다.
 */
@Slf4j
@RequiredArgsConstructor
final class RosterPushes implements RosterEvents {

    static final String DAY_OFF = "쉬는 날";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);

    private final SendPushNotification push;
    private final TeamDirectory teams;
    private final ScheduleMembers members;
    private final AfterCommit afterCommit;

    @Override
    public void announce(RosterAnnouncement announcement) {
        if (announcement.notices().isEmpty()) {
            return;
        }
        String teamName = teamNameOf(announcement.teamId());
        afterCommit.run(() -> announcement.notices().forEach(notice -> send(announcement, teamName, notice)));
    }

    /**
     * 모임장에게 — "카페팀 12월 근무표: 민지님이 모임을 나가 빈 근무 3개가 생겼어요." 모임장은 근무를 짜는 사람이라 차단 관계여도 이름을 본다.
     * 이름은 지금(트랜잭션 안에서) 읽는다 — 탈퇴로 떠났으면 커밋 뒤에는 이름이 지워진다.
     */
    @Override
    public void memberLeft(RosterMemberLeft left) {
        Optional<UUID> owner = teams.membersOf(left.teamId()).stream()
                .filter(member -> member.role() == TeamMemberRole.OWNER)
                .map(TeamMembership::userId)
                .findFirst();
        if (owner.isEmpty() || owner.get().equals(left.userId())) {
            return;
        }
        String teamName = teamNameOf(left.teamId());
        String name = members.nicknamesOf(List.of(left.userId())).getOrDefault(left.userId(), TeamPushes.UNKNOWN_NAME);
        PushNotification notice = memberLeftNotice(left, teamName, name);
        NotificationKey key = NotificationKey.rosterMemberLeft(left.rosterId(), left.userId());
        afterCommit.run(() -> deliver(owner.get(), key, notice, left.rosterId()));
    }

    /** 전환받은 회원에게 — 모임장이 칸을 배정할 때처럼 묻지 않고 알린다(화면 Q6). 커밋된 뒤에만 보낸다. */
    @Override
    public void guestConverted(RosterGuestConverted converted) {
        if (converted.addedShifts() <= 0) {
            return;
        }
        String teamName = teamNameOf(converted.teamId());
        PushNotification notice = convertedNotice(converted, teamName);
        NotificationKey key = NotificationKey.rosterConverted(converted.rosterId(), converted.memberId());
        afterCommit.run(() -> deliver(converted.userId(), key, notice, converted.rosterId()));
    }

    /** 모임 이름은 ‘…’로 감싼다 — 화면 기획의 문구 검토(2026-11-04)대로. 다른 근무표 알림은 아직 따옴표 없이 쓴다. */
    static PushNotification convertedNotice(RosterGuestConverted converted, String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        String lead = team.isBlank() ? "" : team.quoted() + " ";
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(lead + converted.title() + "에 내 근무 " + converted.addedShifts() + "개가 추가됐어요"),
                Map.of(
                        "type", "roster_published",
                        "rosterId", converted.rosterId().toString(),
                        "teamId", converted.teamId().toString()));
    }

    static PushNotification memberLeftNotice(RosterMemberLeft left, String teamName, String name) {
        QuotedTitle team = new QuotedTitle(teamName);
        String lead = team.isBlank() ? "" : team.title() + " ";
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(
                        lead + left.title() + ": " + name + "님이 모임을 나가 빈 근무 " + left.emptiedShifts() + "개가 생겼어요"),
                Map.of(
                        "type", "roster_member_left",
                        "rosterId", left.rosterId().toString(),
                        "teamId", left.teamId().toString()));
    }

    private String teamNameOf(UUID teamId) {
        return Optional.ofNullable(teams.cardsOf(List.of(teamId)).get(teamId))
                .map(TeamCard::name)
                .orElse("");
    }

    /**
     * 근무표 알림은 일의 알림이라 차단 관계를 보지 않는다(2026-10-30 "공과 사는 구분") — 모임장이 일으킨 일이어도 시스템 알림으로 보낸다. 문구는
     * 받는 사람 자신의 근무만 말해 다른 사람을 싣지 않는다.
     */
    private void send(RosterAnnouncement announcement, String teamName, RosterNotice notice) {
        NotificationKey key = notice.kind() == RosterNotice.Kind.REMOVED
                ? NotificationKey.rosterRemoved(announcement.rosterId(), announcement.revision(), notice.userId())
                : NotificationKey.roster(announcement.rosterId(), announcement.revision(), notice.userId());
        deliver(notice.userId(), key, noticeOf(announcement, teamName, notice), announcement.rosterId());
    }

    private void deliver(UUID userId, NotificationKey key, PushNotification notice, UUID rosterId) {
        try {
            push.send(userId, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("roster push failed: user={} roster={}: {}", userId, rosterId, failed.toString());
        }
    }

    static PushNotification noticeOf(RosterAnnouncement announcement, String teamName, RosterNotice notice) {
        QuotedTitle team = new QuotedTitle(teamName);
        String lead = team.isBlank() ? "" : team.title() + " ";
        QuotedTitle roster = new QuotedTitle(announcement.title());
        String type;
        String body;
        switch (notice.kind()) {
            case PUBLISHED -> {
                type = "roster_published";
                body = lead + roster.withSubjectParticle() + " 올라왔어요"
                        + (notice.workDays() > 0 ? ". 내 근무는 " + notice.workDays() + "일이에요" : "");
            }
            case CHANGED -> {
                type = "roster_changed";
                body = notice.changes().size() == 1
                        ? lead + "근무가 바뀌었어요. " + changeOf(notice.changes().getFirst())
                        : lead + "근무 " + notice.changes().size() + "개가 바뀌었어요";
            }
            case REMOVED -> {
                type = "roster_removed";
                body = lead + roster.title() + "에서 빠졌어요. 배정된 근무가 캘린더에서 사라져요";
            }
            default -> throw new IllegalStateException("unknown roster notice " + notice.kind());
        }
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(body),
                Map.of(
                        "type", type,
                        "rosterId", announcement.rosterId().toString(),
                        "teamId", announcement.teamId().toString()));
    }

    /** "12월 12일(토) 오픈 → 마감". 쉬는 날은 "쉬는 날"이다. */
    private static String changeOf(ShiftDayChange change) {
        return DAY.format(change.date()) + " " + side(change.before()) + " → " + side(change.after());
    }

    private static String side(List<String> shifts) {
        return shifts.isEmpty() ? DAY_OFF : String.join(", ", shifts);
    }
}
