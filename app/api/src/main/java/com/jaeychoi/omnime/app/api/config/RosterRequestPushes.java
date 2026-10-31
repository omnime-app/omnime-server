package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 신청 받기 알림(근무표 서버 설계 6절, 화면 3·5절). 갈래는 {@link NotificationCategory#TEAM}, 제목은 모임 이름이다({@link RosterPushes}와
 * 같다). 시각은 근무표의 시간대로 쓴다.
 *
 * <ul>
 *   <li>열기 — "카페팀 12월 근무표 신청을 받고 있어요. 11월 25일(수) 18:00까지 신청해 주세요."
 *   <li>마감 하루 전 — "카페팀 12월 근무표 신청이 내일 마감돼요."
 *   <li>다시 알리기 — "카페팀 12월 근무표 신청을 기다리고 있어요. 11월 25일(수) 18:00까지 신청해 주세요."
 *   <li>마감 바뀜 — "카페팀 12월 근무표 신청 마감이 11월 27일(금) 18:00로 바뀌었어요."
 *   <li>물어보기 — "카페팀 12월 3일(목) 마감 캐셔를 맡아 줄 수 있나요?"
 *   <li>물어보기 답(모임장) — "민지님이 12월 3일 마감을 맡기로 했어요." / "민지님이 12월 3일 마감을 맡기 어렵대요."
 * </ul>
 *
 * <p>{@code data.type}: 열기·마감 하루 전·다시 알리기·마감 바뀜은 {@code roster_requests}(rosterId·teamId), 물어보기는 물어본 사람에게
 * {@code roster_ask}(askId·rosterId·teamId), 물어보기 답은 모임장에게 {@code roster_ask_answered}(rosterId·teamId·askId·status
 * accepted|declined·date·shiftId — 그 칸의 날과 근무, {@code roster_swap_no_candidates}와 같은 이름).
 *
 * <p><b>차단 관계를 보지 않는다</b> — 근무표 알림은 일의 알림이다. 멤버에게 가는 문구는 남을 싣지 않고, 모임장에게 가는 답만 답한 사람의
 * 이름을 싣는다(모임장은 근무를 짜는 사람이라 이름을 본다). 같은 알림은 열쇠가 막고, 커밋된 뒤에만 보낸다. 사용자가 쓴 이름은 로그에 남기지
 * 않는다. 보내다 실패해도 일은 그대로다.
 */
@Slf4j
@RequiredArgsConstructor
final class RosterRequestPushes implements RosterRequestEvents {

    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("M월 d일(E) HH:mm", Locale.KOREAN);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);

    private final SendPushNotification push;
    private final TeamDirectory teams;
    private final ScheduleMembers members;
    private final AfterCommit afterCommit;

    @Override
    public void opened(Roster roster, Collection<UUID> recipients) {
        PushNotification notice = openedNotice(roster, teamNameOf(roster));
        List<UUID> to = List.copyOf(recipients);
        afterCommit.run(() -> to.forEach(
                user -> deliver(user, NotificationKey.rosterRequestsOpened(roster.id(), user), notice, roster.id())));
    }

    @Override
    public void due(Roster roster, Collection<UUID> recipients) {
        PushNotification notice = dueNotice(roster, teamNameOf(roster));
        List<UUID> to = List.copyOf(recipients);
        afterCommit.run(() -> to.forEach(user -> deliver(
                user,
                NotificationKey.rosterRequestsDue(roster.id(), roster.requestDeadline(), user),
                notice,
                roster.id())));
    }

    @Override
    public void reminded(Roster roster, LocalDate day, Collection<UUID> recipients) {
        PushNotification notice = remindedNotice(roster, teamNameOf(roster));
        List<UUID> to = List.copyOf(recipients);
        afterCommit.run(() -> to.forEach(user ->
                deliver(user, NotificationKey.rosterRequestsReminded(roster.id(), day, user), notice, roster.id())));
    }

    @Override
    public void deadlineChanged(Roster roster, Collection<UUID> recipients) {
        PushNotification notice = deadlineChangedNotice(roster, teamNameOf(roster));
        List<UUID> to = List.copyOf(recipients);
        afterCommit.run(() -> to.forEach(user -> deliver(
                user,
                NotificationKey.rosterRequestsDeadlineChanged(
                        roster.id(), roster.requestDeadline(), roster.updatedAt(), user),
                notice,
                roster.id())));
    }

    @Override
    public void asked(Roster roster, RosterAsk ask) {
        PushNotification notice = askedNotice(roster, ask, teamNameOf(roster));
        afterCommit.run(
                () -> deliver(ask.userId(), NotificationKey.rosterAsk(roster.id(), ask.id()), notice, roster.id()));
    }

    /** 이름은 지금(트랜잭션 안에서) 읽는다. 모임장은 차단 관계여도 이름을 본다. */
    @Override
    public void answered(Roster roster, RosterAsk ask) {
        Optional<UUID> owner = ownerOf(roster.teamId());
        if (owner.isEmpty() || owner.get().equals(ask.userId())) {
            return;
        }
        String name = members.nicknamesOf(List.of(ask.userId())).getOrDefault(ask.userId(), TeamPushes.UNKNOWN_NAME);
        PushNotification notice = answeredNotice(roster, ask, teamNameOf(roster), name);
        NotificationKey key = NotificationKey.rosterAskAnswered(roster.id(), ask.id(), answerOf(ask));
        afterCommit.run(() -> deliver(owner.get(), key, notice, roster.id()));
    }

    static PushNotification openedNotice(Roster roster, String teamName) {
        return requestsNotice(
                roster, teamName, rosterLead(roster, teamName) + " 신청을 받고 있어요. " + deadlineOf(roster) + "까지 신청해 주세요");
    }

    static PushNotification dueNotice(Roster roster, String teamName) {
        return requestsNotice(roster, teamName, rosterLead(roster, teamName) + " 신청이 내일 마감돼요");
    }

    static PushNotification remindedNotice(Roster roster, String teamName) {
        return requestsNotice(
                roster, teamName, rosterLead(roster, teamName) + " 신청을 기다리고 있어요. " + deadlineOf(roster) + "까지 신청해 주세요");
    }

    static PushNotification deadlineChangedNotice(Roster roster, String teamName) {
        return requestsNotice(
                roster,
                teamName,
                rosterLead(roster, teamName) + " 신청 마감이 " + deadlineOf(roster) + directionParticleOf(roster)
                        + " 바뀌었어요");
    }

    static PushNotification askedNotice(Roster roster, RosterAsk ask, String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        String lead = team.isBlank() ? "" : team.title() + " ";
        String cell = shiftNameOf(roster, ask)
                + roster.rules()
                        .position(ask.positionId())
                        .map(Position::name)
                        .map(name -> " " + name)
                        .orElse("");
        return askNotice(
                roster,
                ask,
                team,
                lead + DAY.format(ask.date()) + " " + new QuotedTitle(cell).unquotedWithObjectParticle()
                        + " 맡아 줄 수 있나요?");
    }

    /**
     * 모임장에게 가는 답 — 물어본 사람의 알림({@code roster_ask})과 갈래가 다르다. {@code GET /v1/roster-asks/{askId}}는 물어본 사람만 열 수
     * 있어 모임장 앱은 그 시트를 열지 못한다 — {@code roster_ask_answered}로 근무표(rosterId)를 열고, 답(status)과 그 칸(date·shiftId)을 함께 싣는다.
     */
    static PushNotification answeredNotice(Roster roster, RosterAsk ask, String teamName, String name) {
        String shift = new QuotedTitle(shiftNameOf(roster, ask)).unquotedWithObjectParticle();
        String body = ask.status() == AskStatus.ACCEPTED
                ? name + "님이 " + SHORT_DAY.format(ask.date()) + " " + shift + " 맡기로 했어요"
                : name + "님이 " + SHORT_DAY.format(ask.date()) + " " + shift + " 맡기 어렵대요";
        QuotedTitle team = new QuotedTitle(teamName);
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(body),
                Map.of(
                        "type", "roster_ask_answered",
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString(),
                        "askId", ask.id().toString(),
                        "status", answerOf(ask),
                        "date", ask.date().toString(),
                        "shiftId", ask.shiftId()));
    }

    /** 답 — {@code accepted}·{@code declined}. 알림 열쇠의 끝과 같다. */
    private static String answerOf(RosterAsk ask) {
        return ask.status().name().toLowerCase(Locale.ROOT);
    }

    /** "카페팀 12월 근무표" — 모임 이름이 없으면 근무표 이름만. */
    private static String rosterLead(Roster roster, String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        return (team.isBlank() ? "" : team.title() + " ") + roster.title();
    }

    private static String deadlineOf(Roster roster) {
        ZoneId zone = roster.timezone() == null ? ZoneOffset.UTC : roster.timezone();
        return DEADLINE.format(roster.requestDeadline().atZone(zone));
    }

    /**
     * 마감 시각 뒤의 로/으로 — 읽는 소리를 따른다. 정각은 "18시"로 읽어 "18:00로", 아니면 "18시 30분"으로 읽어 "18:30으로".
     * {@link QuotedTitle#withDirectionParticle}은 끝 숫자 "0"을 "영"으로 읽어 정각에도 "으로"를 붙인다.
     */
    private static String directionParticleOf(Roster roster) {
        ZoneId zone = roster.timezone() == null ? ZoneOffset.UTC : roster.timezone();
        return roster.requestDeadline().atZone(zone).getMinute() == 0 ? "로" : "으로";
    }

    private static String shiftNameOf(Roster roster, RosterAsk ask) {
        return roster.rules().shifts().stream()
                .filter(shift -> shift.id().equals(ask.shiftId()))
                .findFirst()
                .map(shift -> shift.name())
                .orElse("근무");
    }

    private static PushNotification requestsNotice(Roster roster, String teamName, String body) {
        QuotedTitle team = new QuotedTitle(teamName);
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(body),
                Map.of(
                        "type", "roster_requests",
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString()));
    }

    private static PushNotification askNotice(Roster roster, RosterAsk ask, QuotedTitle team, String body) {
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(body),
                Map.of(
                        "type", "roster_ask",
                        "askId", ask.id().toString(),
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString()));
    }

    private Optional<UUID> ownerOf(UUID teamId) {
        return teams.membersOf(teamId).stream()
                .filter(member -> member.role() == TeamMemberRole.OWNER)
                .map(TeamMembership::userId)
                .findFirst();
    }

    private String teamNameOf(Roster roster) {
        return Optional.ofNullable(teams.cardsOf(List.of(roster.teamId())).get(roster.teamId()))
                .map(TeamCard::name)
                .orElse("");
    }

    private void deliver(UUID userId, NotificationKey key, PushNotification notice, UUID rosterId) {
        try {
            push.send(userId, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("roster request push failed: user={} roster={}: {}", userId, rosterId, failed.toString());
        }
    }
}
