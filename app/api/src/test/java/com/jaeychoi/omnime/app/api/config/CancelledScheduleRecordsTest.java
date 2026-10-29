package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 제안으로 지운 일정을 되돌리면 같은 id로 돌아온다. "이번 회차만" 지운 것은 그 회차가 지우기 전 모습으로 돌아온다. */
class CancelledScheduleRecordsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-25T10:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);

    private final CancelledScheduleRecords archive = new CancelledScheduleRecords(
            schedules, schedules, overrides, new RestoreOccurrence(overrides), userId -> ZoneId.of("Asia/Seoul"));

    /** 일정째 지운 것은 사본 없이 id만 적고, 되돌리면 지움 표시를 지워 같은 일정이 그대로 돌아온다. */
    @Test
    void bringsBackTheSameScheduleUnderItsOwnId() {
        Schedule original = schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "치과", "스케일링", START_AT, START_AT.plusHours(1), false, "Asia/Seoul", "강남역", null, List.of())));

        CancelledSchedule record = archive.recordOf(USER_ID, original.id());
        schedules.deleteById(original.id(), ScheduleDeletion.by(USER_ID, ScheduleDeletedVia.PROPOSAL));

        assertThat(record.copy()).isNull();
        assertThat(archive.restore(USER_ID, record)).isEqualTo(original.id());
        assertThat(schedules.findByIdAndUserId(original.id(), USER_ID)).contains(original);
    }

    /**
     * 근무표가 만든 근무는 되돌리기로 되살리지 않는다 — 근무는 근무표가 가진 것이다. 어떤 길로 지움 표시가 남았든(옛 앱 지우기·제안) 같다.
     */
    @Test
    void neverBringsBackARosterShift() {
        Schedule shift = schedules.save(Schedule.create(
                        USER_ID,
                        new NewSchedule(
                                "오픈 · 바리스타",
                                null,
                                START_AT,
                                START_AT.plusHours(8),
                                false,
                                "Asia/Seoul",
                                null,
                                null,
                                List.of()))
                .asShiftOf(UUID.randomUUID()));
        CancelledSchedule record = new CancelledSchedule(shift.id(), null);
        for (ScheduleDeletedVia via : List.of(ScheduleDeletedVia.PROPOSAL, ScheduleDeletedVia.ROSTER)) {
            schedules.deleteById(shift.id(), ScheduleDeletion.by(USER_ID, via));

            assertThatThrownBy(() -> archive.restore(USER_ID, record)).isInstanceOf(ScheduleTargetGoneException.class);
            assertThat(schedules.findByIdAndUserId(shift.id(), USER_ID)).isEmpty();
        }
    }

    /** 진짜로 지워진 일정(지움 표시 전의 사본만 남은 것)은 되살릴 행이 없다 — 그 대상만 실패한다. */
    @Test
    void cannotBringBackAScheduleThatIsGoneForGood() {
        CancelledSchedule beforeSoftDelete = new CancelledSchedule(UUID.randomUUID(), "{\"title\":\"치과\"}");

        assertThatThrownBy(() -> archive.restore(USER_ID, beforeSoftDelete))
                .isInstanceOf(ScheduleTargetGoneException.class);
    }

    /** 없는 일정·남의 일정은 지우기와 같은 실패다. 부르는 쪽이 그 대상 하나만 건너뛴다. */
    @Test
    void cannotRecordAScheduleThatIsNotThere() {
        Schedule someoneElses = schedules.save(Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "남의 일정", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of())));

        assertThatThrownBy(() -> archive.recordOf(USER_ID, someoneElses.id()))
                .isInstanceOf(ScheduleTargetGoneException.class);
        assertThatThrownBy(() -> archive.recordOf(USER_ID, UUID.randomUUID()))
                .isInstanceOf(ScheduleTargetGoneException.class);
    }

    /**
     * "이번 회차만" 지운 것을 되돌리면 그 회차의 예외가 지우기 전 모습으로 돌아온다 — 없었으면 예외가 없어지고, 이름만 바꿔
     * 뒀으면 그 이름으로. 계열은 원래 id 그대로다.
     */
    @Test
    void restoresOneOccurrenceToWhatItWasBeforeTheCancel() {
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        LocalDate plain = LocalDate.of(2026, 10, 2);
        LocalDate renamed = LocalDate.of(2026, 10, 9);
        OccurrenceOverride name = OccurrenceOverride.of(renamed, null, null, null, "분기 회의", null);
        overrides.given(weekly.id(), name);

        CancelledSchedule plainCopy = archive.recordOfOccurrence(USER_ID, weekly.id(), plain);
        CancelledSchedule renamedCopy = archive.recordOfOccurrence(USER_ID, weekly.id(), renamed);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(plain));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(renamed));

        assertThat(archive.restore(USER_ID, plainCopy)).isEqualTo(weekly.id());
        assertThat(archive.restore(USER_ID, renamedCopy)).isEqualTo(weekly.id());

        assertThat(overrides.of(weekly.id()).on(plain)).isEmpty();
        assertThat(overrides.of(weekly.id()).on(renamed)).contains(name);
    }

    /** 모임 일정의 지운 회차를 되돌리면 손으로 원래대로 돌린 것처럼 참여자에게 그 회차를 다시 묻는다. */
    @Test
    void restoringAnOccurrenceOfATeamScheduleAsksItsParticipantsAgain() {
        InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
        InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
        CancelledScheduleRecords teamArchive = new CancelledScheduleRecords(
                schedules,
                schedules,
                overrides,
                new RestoreOccurrence(overrides),
                userId -> ZoneId.of("Asia/Seoul"),
                new TeamScheduleChanges(
                        records, members, TeamScheduleChangeNotices.NONE, Clock.fixed(NOW, ZoneOffset.UTC)));
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        UUID participant = UUID.randomUUID();
        records.attach(weekly.id(), USER_ID, UUID.randomUUID(), TeamAudience.ALL, true);
        members.join(weekly.id(), participant, ScheduleRole.EDITOR);
        LocalDate date = LocalDate.of(2026, 10, 2);
        CancelledSchedule copy = teamArchive.recordOfOccurrence(USER_ID, weekly.id(), date);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(date));

        teamArchive.restore(USER_ID, copy);

        assertThat(records.requestsOf(weekly.id(), participant)).singleElement().satisfies(request -> {
            assertThat(request.kind()).isEqualTo(TeamRequestKind.RECONFIRM);
            assertThat(request.status()).isEqualTo(TeamRequestStatus.PENDING);
            assertThat(request.occurrenceDate()).isEqualTo(date);
        });
        assertThat(records.requestsOf(weekly.id(), USER_ID)).isEmpty();
    }

    /** 그사이 계열이 지워졌으면 그 회차는 되살리지 못한다. */
    @Test
    void cannotRestoreAnOccurrenceOfAGoneSeries() {
        Schedule weekly = schedules.save(Schedule.create(USER_ID, weeklyMeeting()));
        CancelledSchedule copy = archive.recordOfOccurrence(USER_ID, weekly.id(), LocalDate.of(2026, 10, 2));
        schedules.deleteById(weekly.id(), ScheduleDeletion.by(USER_ID, ScheduleDeletedVia.APP));

        assertThatThrownBy(() -> archive.restore(USER_ID, copy)).isInstanceOf(ScheduleNotFoundException.class);
    }

    private static NewSchedule weeklyMeeting() {
        return new NewSchedule(
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-25T10:00:00+09:00"),
                OffsetDateTime.parse("2026-09-25T11:00:00+09:00"),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
    }
}
