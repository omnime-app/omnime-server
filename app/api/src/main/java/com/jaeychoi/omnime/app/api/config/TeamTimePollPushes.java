package com.jaeychoi.omnime.app.api.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모임 일정 조율(시간 투표) 알림 — 문구는 사용자가 확정한 표 그대로다(2026-10-06). 모임 일정 알림({@link TeamSchedulePushes})과 같은
 * 방식이다: 갈래는 {@link NotificationCategory#TEAM}이라 "모임" 알림을 끈 사람에게는 가지 않고, 제목은 모임 이름, 본문의 일정 이름은
 * 따옴표(‘’)로 감싸고 사람 이름은 따옴표 없이 "민지 님이"다. 본문은 문장으로 끝낸다({@link PushBodies}).
 *
 * <p><b>커밋된 뒤에만 보낸다.</b> 모임 이름은 부른 트랜잭션 안에서 읽어 두고, 닉네임·시간대는 보낼 때 읽는다. 만든 사람에게는 만든
 * 사람에게 가는 알림(모두 답함)만 간다. 같은 사람에게 같은 투표의 같은 일은 한 번만 간다({@link NotificationKey#teamTimePoll}) —
 * 하루 한 번 되풀이되는 다시 알리기는 알린 때를, 마감 뒤 "확정해 주세요"는 알린 날(투표 시간대)을 키에 붙인다. 보내다 실패해도
 * 다시 보내지 않는다 — 로그만 남긴다(재시도·재전송 장치를 두지 않는다).
 *
 * <p>시각은 받는 사람의 시간대로 쓴다("오후 7시~9시", 마감 "10월 14일 오후 9시", {@link KoreanClock}). 하루 종일로 정한 날짜는 투표
 * 시간대의 날짜 그대로다. 받는 사람의 시간대를 모르면 투표 시간대로 쓴다.
 *
 * <p>누르면 갈 곳은 {@code data.type}이 정하고 {@code pollId}·{@code teamId}를 함께 싣는다. 확정은 만든 일정으로 가는 모임 일정
 * 갈래({@code team_schedule_changed}, {@code scheduleId})다. 보내다 실패해도 투표는 그대로다 — 사람마다 삼키고 남긴다. 일정·모임
 * 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamTimePollPushes implements TeamTimePollEvents {

    /** 마감 뒤 아직 확정하지 않은 투표의 만든 사람에게 하루 한 번. {@code %s}는 ‘일정 이름’이다(사용자 확정 2026-10-06). */
    static final String NUDGE_BODY = "%s 일정을 확정해 주세요. 추천 시간이 준비되어 있어요.";

    /** 첫 후보 날짜가 지나 닫힌 투표의 만든 사람에게. 조사 "의"는 받침과 상관없다(사용자 확정 2026-10-06). */
    static final String EXPIRED_BODY = "%s의 첫 제안 날짜가 지나 일정 조율이 종료됐어요.";

    private final SendPushNotification push;
    private final ScheduleMembers members;
    private final TeamDirectory teams;
    private final UserRepository users;
    private final AfterCommit afterCommit;

    /** "민지 님이 ‘회식’에 가능한 시간을 물어봐요." */
    @Override
    public void asked(TimePoll poll, List<UUID> askedUserIds) {
        List<UUID> recipients = othersThan(poll, askedUserIds);
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "asked");
        afterCommit.run(() -> {
            String body = nameOf(poll.createdBy()) + " 님이 " + quoted(poll.title()) + "에 가능한 시간을 물어봐요.";
            PushNotification notice = notice(poll, teamName, body, "team_time_poll_asked");
            recipients.forEach(user -> send(poll.createdBy(), user, key, notice));
        });
    }

    /** 만든 사람에게 — "‘회식’에 모두 답했어요. 추천 시간을 보고 일정을 확정해 주세요." */
    @Override
    public void allAnswered(TimePoll poll) {
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "all_answered");
        String body = quoted(poll.title()) + "에 모두 답했어요. 추천 시간을 보고 일정을 확정해 주세요.";
        afterCommit.run(() -> send(null, poll.createdBy(), key, notice(poll, teamName, body, "team_time_poll_closed")));
    }

    /** 답하지 않은 사람에게 — "‘회식’ 응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요." */
    @Override
    public void missed(TimePoll poll, List<UUID> missedUserIds) {
        List<UUID> recipients = othersThan(poll, missedUserIds);
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "missed");
        PushNotification notice = notice(
                poll, teamName, quoted(poll.title()) + " 응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요.", "team_time_poll_missed");
        afterCommit.run(() -> recipients.forEach(user -> send(null, user, key, notice)));
    }

    /** 답하지 않은 사람에게 — "‘회식’에 가능한 시간을 골라 주세요. 10월 14일 오후 9시에 마감해요." */
    @Override
    public void reminded(TimePoll poll, List<UUID> pendingUserIds, Instant at) {
        List<UUID> recipients = othersThan(poll, pendingUserIds);
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "reminded", at);
        afterCommit.run(() -> recipients.forEach(user -> {
            String deadline = KoreanClock.dateTime(poll.deadlineAt().atZone(zoneOf(user, poll)));
            String body = quoted(poll.title()) + "에 가능한 시간을 골라 주세요. " + deadline + "에 마감해요.";
            send(poll.createdBy(), user, key, notice(poll, teamName, body, "team_time_poll_asked"));
        }));
    }

    /** 물어본 사람 모두(불참 포함)에게 — "‘회식’이 10월 15일 오후 7시~9시로 확정됐어요." */
    @Override
    public void decided(TimePoll poll, Schedule schedule, List<UUID> askedUserIds) {
        List<UUID> recipients = othersThan(poll, askedUserIds);
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "decided");
        Map<String, String> data = Map.of(
                "type", "team_schedule_changed",
                "scheduleId", schedule.id().toString(),
                "teamId", poll.teamId().toString(),
                "pollId", poll.id().toString());
        afterCommit.run(() -> recipients.forEach(user -> {
            String when = new QuotedTitle(whenOf(poll, schedule, zoneOf(user, poll))).withDirectionParticle();
            String body = subject(poll.title()) + " " + when + " 확정됐어요.";
            send(poll.createdBy(), user, key, notice(teamName, body, data));
        }));
    }

    /** 만든 사람을 뺀 물어본 사람에게 — "민지 님이 ‘회식’ 일정 조율을 취소했어요." */
    @Override
    public void canceled(TimePoll poll, List<UUID> askedUserIds) {
        List<UUID> recipients = othersThan(poll, askedUserIds);
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "canceled");
        afterCommit.run(() -> {
            String body = nameOf(poll.createdBy()) + " 님이 " + quoted(poll.title()) + " 일정 조율을 취소했어요.";
            PushNotification notice = notice(poll, teamName, body, "team_time_poll_canceled");
            recipients.forEach(user -> send(poll.createdBy(), user, key, notice));
        });
    }

    /** 만든 사람에게 — "‘회식’ 응답이 마감됐어요. 추천 시간을 보고 일정을 확정해 주세요." */
    @Override
    public void deadlinePassed(TimePoll poll) {
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "deadline_owner");
        String body = quoted(poll.title()) + " 응답이 마감됐어요. 추천 시간을 보고 일정을 확정해 주세요.";
        afterCommit.run(() -> send(null, poll.createdBy(), key, notice(poll, teamName, body, "team_time_poll_closed")));
    }

    /**
     * 만든 사람에게 하루 한 번 — {@value #NUDGE_BODY}. 알린 날(투표 시간대의 그날)을 키에 붙인다 — 같은 날 두 번 불려도 한 통이다.
     */
    @Override
    public void nudged(TimePoll poll, Instant at) {
        String teamName = teamNameOf(poll);
        NotificationKey key =
                NotificationKey.teamTimePoll(poll.id(), "nudged_" + LocalDate.ofInstant(at, poll.timezone()));
        String body = NUDGE_BODY.formatted(quoted(poll.title()));
        afterCommit.run(() -> send(null, poll.createdBy(), key, notice(poll, teamName, body, "team_time_poll_closed")));
    }

    /** 만든 사람에게 — {@value #EXPIRED_BODY}. */
    @Override
    public void expired(TimePoll poll) {
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "expired");
        String body = EXPIRED_BODY.formatted(quoted(poll.title()));
        afterCommit.run(
                () -> send(null, poll.createdBy(), key, notice(poll, teamName, body, "team_time_poll_expired")));
    }

    /** 정한 때 — 시간대 투표는 "10월 15일 오후 7시~9시"(받는 사람 시간대), 하루 종일은 "10월 16일~18일"(투표 시간대의 날짜). */
    private static String whenOf(TimePoll poll, Schedule schedule, ZoneId viewer) {
        if (poll.unit() == TimePollUnit.DAY) {
            return KoreanClock.days(
                    schedule.startAt().atZoneSameInstant(poll.timezone()).toLocalDate(),
                    schedule.endAt()
                            .atZoneSameInstant(poll.timezone())
                            .toLocalDate()
                            .minusDays(1));
        }
        return KoreanClock.range(
                schedule.startAt().atZoneSameInstant(viewer), schedule.endAt().atZoneSameInstant(viewer), true, true);
    }

    private static List<UUID> othersThan(TimePoll poll, List<UUID> users) {
        return users.stream()
                .filter(user -> !user.equals(poll.createdBy()))
                .distinct()
                .toList();
    }

    private static PushNotification notice(TimePoll poll, String teamName, String body, String type) {
        return notice(
                teamName,
                body,
                Map.of(
                        "type", type,
                        "pollId", poll.id().toString(),
                        "teamId", poll.teamId().toString()));
    }

    private static PushNotification notice(String teamName, String body, Map<String, String> data) {
        QuotedTitle name = new QuotedTitle(teamName);
        return new PushNotification(
                name.isBlank() ? TeamPushes.FALLBACK_TITLE : name.title(), PushBodies.sentence(body), data);
    }

    /** "‘회식’". 이름이 비었으면 "일정"으로 — 빈 따옴표가 되지 않게. */
    private static String quoted(String title) {
        return titleOf(title).quoted();
    }

    /** "‘회식’이", "‘제주 여행’이", "‘모임’이" — 이/가는 이름 받침에 맞춘다. */
    private static String subject(String title) {
        return titleOf(title).quotedWithSubjectParticle();
    }

    private static QuotedTitle titleOf(String title) {
        QuotedTitle name = new QuotedTitle(title);
        return name.isBlank() ? new QuotedTitle("일정") : name;
    }

    private String teamNameOf(TimePoll poll) {
        return Optional.ofNullable(teams.cardsOf(List.of(poll.teamId())).get(poll.teamId()))
                .map(TeamCard::name)
                .orElse("");
    }

    private String nameOf(UUID userId) {
        return members.nicknamesOf(List.of(userId)).getOrDefault(userId, TeamPushes.UNKNOWN_NAME);
    }

    private ZoneId zoneOf(UUID userId, TimePoll poll) {
        return users.findById(userId).map(User::timezone).orElse(poll.timezone());
    }

    /**
     * @param actor 이 알림을 일으킨 사람. 받는 사람과 차단 관계면 보내지 않는다(N1). 모임 전체·정기 작업의 알림은 비운다(N2)
     */
    private void send(UUID actor, UUID user, NotificationKey key, PushNotification notice) {
        try {
            push.sendFrom(actor, user, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("team time poll push failed: user={} key={}: {}", user, key.value(), failed.toString());
        }
    }
}
