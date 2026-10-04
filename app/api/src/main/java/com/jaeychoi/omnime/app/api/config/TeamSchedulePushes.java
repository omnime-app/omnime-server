package com.jaeychoi.omnime.app.api.config;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamChangeEffect;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChange;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모임 일정 알림 — 문구는 화면 문서의 알림 표 그대로다(모임 일정 상세 설계 9절). 갈래는 {@link NotificationCategory#TEAM}이라 받는
 * 사람이 "모임" 알림을 끄면 아무것도 가지 않는다. 제목은 모임 이름이고({@link TeamPushes}와 같다) 본문의 일정 이름은 홑낫표로 감싼다.
 *
 * <p><b>커밋된 뒤에만 보낸다.</b> 일정 이름·모임 이름·받는 사람은 부른 트랜잭션 안에서 읽어 두고(지운 일정은 그 뒤에 읽을 곳이 없다),
 * 닉네임·시간대는 보낼 때 읽는다. 한 일을 한 사람에게는 보내지 않는다.
 *
 * <p>날짜·시간이 바뀐 알림은 받는 사람의 시간대로 쓴다(하루 종일이면 일정의 날짜 그대로). 같은 일정을 짧게 여러 번 고쳐도 같은 값으로는
 * 다시 보내지 않는다 — 장부 키가 바뀐 뒤 시각이다({@link NotificationKey#teamScheduleTime}).
 *
 * <p>알림 표에 없는 "알리기만" 변경(성격 규칙상 다시 묻지 않는 날짜·시간 변경)의 문구는 같은 꼴로 짓는다 — 할 일 "「보고서」 마감이 10월
 * 20일로 변경됐어요", 기념일 "「팀 창립일」 날짜가 10월 20일로 변경됐어요", 챌린지 "「러닝」 시간이 07:00~08:00으로 변경됐어요".
 *
 * <p>누르면 갈 곳은 {@code data.type}이 정하고 {@code scheduleId}·{@code teamId}를 함께 싣는다. 보내다 실패해도 바뀐 상태는 그대로다 —
 * 사람마다 삼키고 남긴다. 일정·모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamSchedulePushes implements TeamScheduleEvents, TeamScheduleChangeNotices {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d일", Locale.KOREAN);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN);
    private static final String ASK_AGAIN = ". 참여 여부를 다시 알려 주세요";

    private final SendPushNotification push;
    private final ScheduleMembers members;
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final UserRepository users;
    private final AfterCommit afterCommit;

    @Override
    public void requested(ScheduleTeam team, List<TeamScheduleRequest> invites) {
        List<TeamScheduleRequest> recipients = invites.stream()
                .filter(invite -> !invite.userId().equals(team.ownerId()))
                .toList();
        if (recipients.isEmpty()) {
            return;
        }
        Story story = storyOf(team);
        afterCommit.run(() -> {
            String body = nameOf(team.ownerId()) + " 님이 " + story.quoted() + " 참여를 요청했어요";
            recipients.forEach(invite -> send(
                    invite.userId(),
                    NotificationKey.teamSchedule(team.scheduleId(), "requested:" + invite.id()),
                    story.notice(body, "team_schedule_requested")));
        });
    }

    @Override
    public void declined(ScheduleTeam team, TeamScheduleRequest invite) {
        toOwner(team, invite.userId(), " 참여를 거절했어요", "team_schedule_declined", "declined:" + invite.id());
    }

    @Override
    public void rejoined(ScheduleTeam team, TeamScheduleRequest invite) {
        toOwner(team, invite.userId(), "에 참여로 바꿨어요", "team_schedule_rejoined", "rejoined:" + invite.id());
    }

    @Override
    public void left(ScheduleTeam team, UUID userId, Instant at) {
        if (userId.equals(team.ownerId())) {
            return;
        }
        Story story = storyOf(team);
        NotificationKey key = NotificationKey.teamSchedule(team.scheduleId(), "left:" + userId, at);
        afterCommit.run(() -> send(
                team.ownerId(),
                key,
                story.notice(nameOf(userId) + " 님이 " + story.quoted() + "에서 나갔어요", "team_schedule_left")));
    }

    @Override
    public void applied(ScheduleTeam team, TeamScheduleRequest application) {
        if (application.userId().equals(team.ownerId())) {
            return;
        }
        Story story = storyOf(team);
        NotificationKey key =
                NotificationKey.teamSchedule(team.scheduleId(), "applied:" + application.id(), application.createdAt());
        afterCommit.run(() -> send(
                team.ownerId(),
                key,
                story.notice(
                        nameOf(application.userId()) + " 님이 " + story.quoted() + " 참여를 신청했어요",
                        "team_schedule_applied")));
    }

    @Override
    public void applicationDecided(ScheduleTeam team, TeamScheduleRequest application) {
        if (application.userId().equals(application.decidedBy())) {
            return;
        }
        boolean approved = application.status() == TeamRequestStatus.ACCEPTED;
        Story story = storyOf(team);
        String body = approved ? story.quoted() + " 참여가 확정됐어요. 캘린더에 추가했어요" : story.quoted() + " 참여 신청이 거절됐어요";
        String type = approved ? "team_schedule_apply_approved" : "team_schedule_apply_declined";
        NotificationKey key =
                NotificationKey.teamSchedule(team.scheduleId(), type + ":" + application.id(), application.decidedAt());
        afterCommit.run(() -> send(application.userId(), key, story.notice(body, type)));
    }

    @Override
    public void deleted(ScheduleTeam team, String title, UUID actor, List<UUID> joined, Instant at) {
        List<UUID> recipients = joined.stream()
                .filter(user -> !user.equals(actor) && !user.equals(team.ownerId()))
                .distinct()
                .toList();
        if (recipients.isEmpty()) {
            return;
        }
        Story story = new Story(team, title, teamNameOf(team));
        PushNotification notice = story.notice(story.quoted() + " 일정이 삭제됐어요", "team_schedule_deleted");
        NotificationKey key = NotificationKey.teamSchedule(team.scheduleId(), "deleted");
        afterCommit.run(() -> recipients.forEach(user -> send(user, key, notice)));
    }

    @Override
    public void managerAssigned(ScheduleTeam team, Instant at) {
        Story story = storyOf(team);
        NotificationKey key = NotificationKey.teamSchedule(team.scheduleId(), "manager:" + team.ownerId(), at);
        afterCommit.run(() ->
                send(team.ownerId(), key, story.notice(story.quoted() + "의 관리자가 됐어요", "schedule_manager_assigned")));
    }

    /**
     * 날짜·시간·장소가 바뀌었다. 다시 묻기면 다시 물은 사람(바꾼 사람·주인 제외)에게, 알리기만이면 바꾼 사람을 뺀 참여자(주인 포함, 그
     * 회차에서 빠진 사람 제외)에게 보낸다. 날짜·시간과 장소가 함께 바뀌면 날짜·시간 알림 하나다.
     */
    @Override
    public void changed(Notice notice) {
        Optional<ScheduleTeam> found = records.teamOf(notice.scheduleId());
        if (found.isEmpty() || notice.effect() == TeamChangeEffect.NONE) {
            return;
        }
        ScheduleTeam team = found.get();
        Optional<Schedule> schedule = schedules.findByIdAndUserId(team.scheduleId(), team.ownerId());
        if (schedule.isEmpty()) {
            return;
        }
        Optional<When> when = whenOf(schedule.get(), notice.occurrenceDate());
        if (when.isEmpty()) {
            return;
        }
        List<UUID> recipients = notice.effect() == TeamChangeEffect.RECONFIRM
                ? notice.reconfirmed().stream()
                        .filter(user -> !user.equals(notice.editorId()))
                        .toList()
                : participantsBut(team, notice.editorId(), notice.occurrenceDate());
        if (recipients.isEmpty()) {
            return;
        }
        Story story = new Story(team, schedule.get().title(), teamNameOf(team));
        Change change = new Change(team.categoryType(), notice.effect(), notice.change(), when.get());
        afterCommit.run(() -> recipients.forEach(user -> zoneOf(user).ifPresent(zone -> {
            Phrase phrase = change.phraseIn(zone, story.quoted());
            send(
                    user,
                    change.keyFor(team.scheduleId(), notice.occurrenceDate(), phrase.type()),
                    story.notice(phrase.body(), phrase.type()));
        })));
    }

    /** 바꾼 사람을 뺀 참여자(주인 포함). 회차 하나를 바꿨으면 그 회차에서 빠진 사람은 뺀다. */
    private List<UUID> participantsBut(ScheduleTeam team, UUID editorId, LocalDate occurrenceDate) {
        Set<UUID> skipped = occurrenceDate == null
                ? Set.of()
                : records.skipsFor(List.of(team.scheduleId()))
                        .getOrDefault(team.scheduleId(), Map.of())
                        .getOrDefault(occurrenceDate, Set.of());
        Set<UUID> everyone = new LinkedHashSet<>();
        everyone.add(team.ownerId());
        members.membersOf(team.scheduleId()).stream()
                .map(ScheduleMember::userId)
                .forEach(everyone::add);
        return everyone.stream()
                .filter(user -> !user.equals(editorId) && !skipped.contains(user))
                .toList();
    }

    /** 바뀐 뒤의 모습 — 계열이면 일정, 회차면 그 회차. 회차가 없어졌으면(지웠다) 비어 있다. */
    private Optional<When> whenOf(Schedule schedule, LocalDate occurrenceDate) {
        if (occurrenceDate == null) {
            return Optional.of(new When(
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.recurrence() != ScheduleRecurrence.NONE,
                    schedule.location(),
                    schedule.timezone()));
        }
        return ScheduleOccurrences.of(schedule, schedule.timezone(), overrides.of(schedule.id()))
                .occurrenceOn(occurrenceDate)
                .map(occurrence -> When.of(occurrence, schedule.timezone()));
    }

    private void toOwner(ScheduleTeam team, UUID actor, String tail, String type, String what) {
        if (actor.equals(team.ownerId())) {
            return;
        }
        Story story = storyOf(team);
        NotificationKey key = NotificationKey.teamSchedule(team.scheduleId(), what);
        afterCommit.run(
                () -> send(team.ownerId(), key, story.notice(nameOf(actor) + " 님이 " + story.quoted() + tail, type)));
    }

    /** 일정 이름과 모임 이름 — 부른 트랜잭션 안에서 읽는다. 일정이 없으면 이름을 비운다(빈 홑낫표가 되지 않게 "일정"). */
    private Story storyOf(ScheduleTeam team) {
        String title = schedules
                .findByIdAndUserId(team.scheduleId(), team.ownerId())
                .map(Schedule::title)
                .orElse("");
        return new Story(team, title, teamNameOf(team));
    }

    private String teamNameOf(ScheduleTeam team) {
        return Optional.ofNullable(teams.cardsOf(List.of(team.teamId())).get(team.teamId()))
                .map(TeamCard::name)
                .orElse("");
    }

    private String nameOf(UUID userId) {
        return members.nicknamesOf(List.of(userId)).getOrDefault(userId, TeamPushes.UNKNOWN_NAME);
    }

    private Optional<ZoneId> zoneOf(UUID userId) {
        return users.findById(userId).map(User::timezone);
    }

    private void send(UUID user, NotificationKey key, PushNotification notice) {
        try {
            push.send(user, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("team schedule push failed: user={} key={}: {}", user, key.value(), failed.toString());
        }
    }

    /** 알림 한 통의 바탕 — 어느 모임의 어느 일정인가. */
    private record Story(ScheduleTeam team, String title, String teamName) {

        String quoted() {
            QuotedTitle name = new QuotedTitle(title);
            return name.isBlank() ? new QuotedTitle("일정").bracketed() : name.bracketed();
        }

        PushNotification notice(String body, String type) {
            QuotedTitle name = new QuotedTitle(teamName);
            return new PushNotification(
                    name.isBlank() ? TeamPushes.FALLBACK_TITLE : name.title(),
                    body,
                    Map.of(
                            "type", type,
                            "scheduleId", team.scheduleId().toString(),
                            "teamId", team.teamId().toString()));
        }
    }

    /**
     * 바뀐 뒤의 날짜·시간·장소.
     *
     * @param series 반복 계열 전체를 고쳤다(회차가 아니다)
     * @param zone 일정의 시간대 — 하루 종일의 날짜를 센다
     */
    private record When(
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            boolean series,
            String location,
            ZoneId zone) {

        static When of(ScheduleOccurrence occurrence, ZoneId zone) {
            return new When(
                    occurrence.startAt(), occurrence.endAt(), occurrence.allDay(), false, occurrence.location(), zone);
        }

        /** 하루 종일의 날짜 — "10월 16일", "10월 16일~18일", "10월 30일~11월 2일". 끝이 자정 정각이면 그 전날까지다. */
        String dates() {
            LocalDate first = startAt.atZoneSameInstant(zone).toLocalDate();
            LocalDate last = lastDay(zone);
            if (!last.isAfter(first)) {
                return MONTH_DAY.format(first);
            }
            DateTimeFormatter tail =
                    last.getMonth() == first.getMonth() && last.getYear() == first.getYear() ? DAY : MONTH_DAY;
            return MONTH_DAY.format(first) + "~" + tail.format(last);
        }

        /**
         * 시각 — 날이 그대로면 "15:00~17:00", 날을 붙여야 하면 "10월 16일 15:00~17:00", 여러 날이면 "10월 16일 15:00~10월 17일 11:00".
         * 반복 계열이면 날을 붙이지 않는다.
         */
        String times(ZoneId viewer, boolean withDate) {
            ZonedDateTime start = startAt.atZoneSameInstant(viewer);
            String from = (withDate && !series ? MONTH_DAY.format(start) + " " : "") + TIME.format(start);
            if (endAt == null || !endAt.isAfter(startAt)) {
                return from;
            }
            ZonedDateTime end = endAt.atZoneSameInstant(viewer);
            boolean sameDay = end.toLocalDate().equals(start.toLocalDate());
            return from + "~" + (sameDay || series ? "" : MONTH_DAY.format(end) + " ") + TIME.format(end);
        }

        /** 날과 시각 — 할 일의 마감. "10월 20일", "10월 20일 18:00". */
        String deadline(ZoneId viewer) {
            return allDay
                    ? MONTH_DAY.format(startAt.atZoneSameInstant(zone))
                    : MONTH_DAY.format(startAt.atZoneSameInstant(viewer)) + " "
                            + TIME.format(startAt.atZoneSameInstant(viewer));
        }

        boolean spansDays(ZoneId viewer) {
            return endAt != null
                    && endAt.isAfter(startAt)
                    && !endAt.atZoneSameInstant(viewer)
                            .toLocalDate()
                            .equals(startAt.atZoneSameInstant(viewer).toLocalDate());
        }

        private LocalDate lastDay(ZoneId at) {
            LocalDate first = startAt.atZoneSameInstant(at).toLocalDate();
            if (endAt == null || !endAt.isAfter(startAt)) {
                return first;
            }
            ZonedDateTime end = endAt.atZoneSameInstant(at);
            return end.toLocalTime().equals(LocalTime.MIDNIGHT)
                    ? end.toLocalDate().minusDays(1)
                    : end.toLocalDate();
        }
    }

    private record Phrase(String type, String body) {}

    /** 무엇이 어떻게 바뀌었나 — 받는 사람의 시간대로 문구를 짓는다. */
    private record Change(TeamCategoryType type, TeamChangeEffect effect, TeamScheduleChange change, When when) {

        Phrase phraseIn(ZoneId viewer, String quoted) {
            if (!change.touchesTime()) {
                QuotedTitle place = new QuotedTitle(when.location());
                return new Phrase(
                        "team_schedule_place_changed",
                        place.isBlank()
                                ? quoted + " 장소가 삭제됐어요"
                                : quoted + " 장소가 " + place.withDirectionParticle() + " 변경됐어요");
            }
            if (effect == TeamChangeEffect.RECONFIRM) {
                return new Phrase("team_schedule_time_changed", moved(viewer, quoted) + ASK_AGAIN);
            }
            String body =
                    switch (type) {
                        case TODO -> quoted + " 마감이 " + particle(when.deadline(viewer)) + " 변경됐어요";
                        case ANNIVERSARY -> quoted + " 날짜가 " + particle(when.dates()) + " 변경됐어요";
                        case CHALLENGE -> when.allDay()
                                ? quoted + " 하루 종일로 변경됐어요"
                                : quoted + " 시간이 " + particle(when.times(viewer, false)) + " 변경됐어요";
                        case PLAIN, ITINERARY -> moved(viewer, quoted);
                    };
            return new Phrase("team_schedule_changed", body);
        }

        /** 날짜·시간 바뀜의 앞부분 — "「프로젝트 회의」 시간이 15:00~17:00으로 변경됐어요". 반복 규칙이 바뀌었으면 무엇이 바뀌었는지만. */
        private String moved(ZoneId viewer, String quoted) {
            if (when.series() && (change.daysChanged() || (when.allDay() && change.startDayChanged()))) {
                return quoted + " 반복 일정이 변경됐어요";
            }
            if (when.allDay()) {
                return quoted + " 날짜가 " + particle(when.dates()) + " 변경됐어요";
            }
            boolean withDate = change.startDayChanged() || change.endDayChanged() || when.spansDays(viewer);
            return quoted + " 시간이 " + particle(when.times(viewer, withDate)) + " 변경됐어요";
        }

        NotificationKey keyFor(UUID scheduleId, LocalDate occurrenceDate, String phraseType) {
            if (phraseType.equals("team_schedule_place_changed")) {
                return NotificationKey.teamSchedule(
                        scheduleId,
                        "place_changed:" + (occurrenceDate == null ? "series" : occurrenceDate) + ":"
                                + digest(when.location()));
            }
            return NotificationKey.teamScheduleTime(
                    scheduleId,
                    phraseType.equals("team_schedule_time_changed") ? "time_changed" : "changed",
                    occurrenceDate,
                    when.startAt().toInstant(),
                    Optional.ofNullable(when.endAt())
                            .map(OffsetDateTime::toInstant)
                            .orElse(null));
        }

        private static String particle(String text) {
            return new QuotedTitle(text).withDirectionParticle();
        }

        /** 장소 글을 키에 그대로 넣지 않는다 — 장부 키는 로그에 남는다. */
        private static String digest(String location) {
            String text = location == null ? "" : location.strip();
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
                return String.format("%016x", new BigInteger(1, hash).shiftRight(192));
            } catch (NoSuchAlgorithmException missing) {
                throw new IllegalStateException("SHA-256 is always available", missing);
            }
        }
    }
}
