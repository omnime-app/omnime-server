package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.poll.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePoll;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모임 일정 시간 투표 알림 — 문구는 화면 최종안 9절 그대로다(시간 정하기 서버 설계 9절). 모임 일정 알림({@link TeamSchedulePushes})과 같은
 * 방식이다: 갈래는 {@link NotificationCategory#TEAM}이라 "모임" 알림을 끈 사람에게는 가지 않고, 제목은 모임 이름, 본문의 일정 이름은
 * 따옴표(‘’)로 감싸고 사람 이름은 따옴표 없이 "민지 님이"다.
 *
 * <p><b>커밋된 뒤에만 보낸다.</b> 모임 이름은 부른 트랜잭션 안에서 읽어 두고, 닉네임은 보낼 때 읽는다. 만든 사람에게는 보내지 않는다.
 * 같은 사람에게 같은 투표의 같은 일은 한 번만 간다({@link NotificationKey#teamTimePoll}).
 *
 * <p>누르면 갈 곳은 {@code data.type}이 정하고 {@code pollId}·{@code teamId}를 함께 싣는다. 보내다 실패해도 투표는 그대로다 — 사람마다
 * 삼키고 남긴다. 일정·모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamTimePollPushes implements TeamTimePollEvents {

    private final SendPushNotification push;
    private final ScheduleMembers members;
    private final TeamDirectory teams;
    private final AfterCommit afterCommit;

    /** "민지 님이 ‘회식’의 되는 시간을 물어요". */
    @Override
    public void asked(TimePoll poll, List<UUID> askedUserIds) {
        List<UUID> recipients = askedUserIds.stream()
                .filter(user -> !user.equals(poll.createdBy()))
                .distinct()
                .toList();
        if (recipients.isEmpty()) {
            return;
        }
        String teamName = teamNameOf(poll);
        NotificationKey key = NotificationKey.teamTimePoll(poll.id(), "asked");
        afterCommit.run(() -> {
            String body = nameOf(poll.createdBy()) + " 님이 " + quoted(poll.title()) + "의 되는 시간을 물어요";
            PushNotification notice = notice(poll, teamName, body, "team_time_poll_asked");
            recipients.forEach(user -> send(user, key, notice));
        });
    }

    private static PushNotification notice(TimePoll poll, String teamName, String body, String type) {
        QuotedTitle name = new QuotedTitle(teamName);
        return new PushNotification(
                name.isBlank() ? TeamPushes.FALLBACK_TITLE : name.title(),
                body,
                Map.of(
                        "type", type,
                        "pollId", poll.id().toString(),
                        "teamId", poll.teamId().toString()));
    }

    /** 이름이 비었으면 "일정"으로 — 빈 따옴표가 되지 않게. */
    private static String quoted(String title) {
        QuotedTitle name = new QuotedTitle(title);
        return (name.isBlank() ? new QuotedTitle("일정") : name).quoted();
    }

    private String teamNameOf(TimePoll poll) {
        return Optional.ofNullable(teams.cardsOf(List.of(poll.teamId())).get(poll.teamId()))
                .map(TeamCard::name)
                .orElse("");
    }

    private String nameOf(UUID userId) {
        return members.nicknamesOf(List.of(userId)).getOrDefault(userId, TeamPushes.UNKNOWN_NAME);
    }

    private void send(UUID user, NotificationKey key, PushNotification notice) {
        try {
            push.send(user, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("team time poll push failed: user={} key={}: {}", user, key.value(), failed.toString());
        }
    }
}
