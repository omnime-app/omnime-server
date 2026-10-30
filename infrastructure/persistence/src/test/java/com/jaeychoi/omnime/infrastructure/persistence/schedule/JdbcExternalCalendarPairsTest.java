package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.Pair;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairRequest;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairWrite;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.Release;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 외부 캘린더 짝을 실제 Postgres에 건다 — 만들 때 적은 방향이 저장을 거쳐 그대로 읽히는지, 짝 목록이 소유한 그 제공자의
 * 짝만 id 순으로 훑는지, 그리고 동기화를 끌 때 지울 것만 지우고(딸린 행까지) 나머지는 짝만 푸는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcExternalCalendarPairsTest {

    private static final String APPLE = "apple_local";
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcExternalCalendarPairs pairs;
    private UUID owner;
    private UUID other;
    private UUID team;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        pairs = new JdbcExternalCalendarPairs(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager));
        owner = user();
        other = user();
        // 옛 짝 칸은 아무 제공자 키나 받았지만 이음 표는 제공자 목록에 있는 것만 받는다. "다른 캘린더"를 목록에 둔다.
        jdbc.update(
                """
                INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order)
                VALUES ('google_calendar', '구글 캘린더', 'CALENDAR', TRUE, 30)
                ON CONFLICT (provider_key) DO NOTHING
                """);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, other);
        if (team != null) {
            jdbc.update("DELETE FROM teams WHERE id = ?", team);
        }
    }

    /** 한 건 수정의 짝 적기와 같다 — 방향은 그대로, 버전은 한 칸, 이미 같은 짝이면 버전도 그대로. */
    @Test
    void pairOwnedWritesThePairsOfMyOwnSchedulesLikeTheSingleUpdate() {
        Schedule first = schedules.save(Schedule.create(owner, unpaired()));
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        long firstVersion = version(first.id());
        long importedVersion = version(imported.id());

        List<PairWrite> written = pairs.pairOwned(
                owner,
                List.of(
                        new PairRequest(first.id(), new ExternalCalendarLink(APPLE, "EK-2")),
                        new PairRequest(imported.id(), new ExternalCalendarLink(APPLE, "EK-1"))));

        assertThat(written).containsExactly(PairWrite.PAIRED, PairWrite.PAIRED);
        assertThat(schedules.findByIdAndUserId(first.id(), owner).orElseThrow().externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-2", false));
        assertThat(version(first.id())).isEqualTo(firstVersion + 1);
        assertThat(version(imported.id())).isEqualTo(importedVersion);
        assertThat(schedules
                        .findByIdAndUserId(imported.id(), owner)
                        .orElseThrow()
                        .externalCalendar()
                        .imported())
                .isTrue();
    }

    /** 모임 일정·남의 일정·함께하는 일정은 접근 판단이 따로라 손대지 않고 돌려보낸다. */
    @Test
    void pairOwnedLeavesTeamSchedulesAndOthersSchedulesToTheSingleUpdate() {
        Schedule teamSchedule = teamSchedule(owner);
        Schedule theirs = schedules.save(Schedule.create(other, unpaired()));
        join(theirs.id(), owner);

        List<PairWrite> written = pairs.pairOwned(
                owner,
                List.of(
                        new PairRequest(teamSchedule.id(), new ExternalCalendarLink(APPLE, "EK-1")),
                        new PairRequest(theirs.id(), new ExternalCalendarLink(APPLE, "EK-2"))));

        assertThat(written).containsExactly(PairWrite.NOT_OWNED, PairWrite.NOT_OWNED);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_event_links WHERE schedule_id IN (?, ?)",
                        Integer.class,
                        teamSchedule.id(),
                        theirs.id()))
                .isZero();
    }

    /**
     * 내가 주인인 모임 일정의 짝도 내 행에 적혀 같은 인덱스에 걸린다. 남이 가진 짝이면 그 자리에서 거르고, 아니면 잡아 두어 뒤의
     * 개인 일정이 가져가지 못하게 한다 — 그러지 않으면 뒤이은 한 건 수정이 부딪혀 요청 전체가 409가 된다.
     */
    @Test
    void pairOwnedHoldsTheEventsOfMyTeamSchedulesToo() {
        schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule teamTaken = teamSchedule(owner);
        Schedule teamFree = schedules.save(Schedule.create(owner, unpaired()));
        jdbc.update(
                "UPDATE schedules SET team_id = ?, team_audience = 'SELECTED', team_apply_open = TRUE,"
                        + " team_category_type = 'PLAIN', team_participants_can_edit = TRUE WHERE id = ?",
                team,
                teamFree.id());
        Schedule personal = schedules.save(Schedule.create(owner, unpaired()));

        List<PairWrite> written = pairs.pairOwned(
                owner,
                List.of(
                        new PairRequest(teamTaken.id(), new ExternalCalendarLink(APPLE, "EK-1")),
                        new PairRequest(teamFree.id(), new ExternalCalendarLink(APPLE, "EK-2")),
                        new PairRequest(personal.id(), new ExternalCalendarLink(APPLE, "EK-2"))));

        assertThat(written).containsExactly(PairWrite.TAKEN, PairWrite.NOT_OWNED, PairWrite.TAKEN);
    }

    /** 유니크 인덱스에 걸리기 전에 거른다 — 하나 때문에 묶음 전체가 되돌아가지 않는다. */
    @Test
    void pairOwnedSkipsPairsHeldByAnotherScheduleOrClaimedEarlierInTheBatch() {
        schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule first = schedules.save(Schedule.create(owner, unpaired()));
        Schedule second = schedules.save(Schedule.create(owner, unpaired()));
        Schedule third = schedules.save(Schedule.create(owner, unpaired()));

        List<PairWrite> written = pairs.pairOwned(
                owner,
                List.of(
                        new PairRequest(first.id(), new ExternalCalendarLink(APPLE, "EK-1")),
                        new PairRequest(second.id(), new ExternalCalendarLink(APPLE, "EK-2")),
                        new PairRequest(third.id(), new ExternalCalendarLink(APPLE, "EK-2"))));

        assertThat(written).containsExactly(PairWrite.TAKEN, PairWrite.PAIRED, PairWrite.TAKEN);
        assertThat(schedules
                        .findByIdAndUserId(second.id(), owner)
                        .orElseThrow()
                        .externalCalendar()
                        .eventId())
                .isEqualTo("EK-2");
        assertThat(schedules
                        .findByIdAndUserId(first.id(), owner)
                        .orElseThrow()
                        .externalCalendar()
                        .isPresent())
                .isFalse();
    }

    /** 방향은 새 칸 하나에 담긴다. 저장과 읽기 어느 한쪽이 빠뜨리면 끄기가 가져온 사본을 우리 원본으로 읽고 남긴다. */
    /**
     * 짝을 붙이고·바꾸고·묶음으로 적고·끄기로 풀고·모임 일정을 넘기는 동안 이음 표가 일정마다 하나다. 넘긴 모임 일정의 짝은
     * 풀리고, 받은 사람에게 기기 연결이 생기지 않는다.
     */
    @Test
    void keepsOneLinkPerScheduleThroughEveryWrite() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule exported = exported("EK-2");
        Schedule batched = schedules.save(Schedule.create(owner, unpaired()));
        pairs.pairOwned(owner, List.of(new PairRequest(batched.id(), new ExternalCalendarLink(APPLE, "EK-3"))));
        schedules.update(exported.id(), owner, current -> current.applying(pairing("EK-4", false)));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_event_links WHERE schedule_id IN (?, ?, ?)",
                        Integer.class,
                        imported.id(),
                        exported.id(),
                        batched.id()))
                .isEqualTo(3);

        Schedule handedOver = teamSchedule(owner);
        schedules.update(handedOver.id(), owner, current -> current.applying(pairing("EK-5", false)));
        new JdbcTeamScheduleOwners(new NamedParameterJdbcTemplate(jdbc))
                .handOver(handedOver.id(), owner, other, java.time.Instant.parse("2026-10-26T00:00:00Z"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_event_links WHERE schedule_id = ?",
                        Integer.class,
                        handedOver.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_connections WHERE user_id = ?", Integer.class, other))
                .as("넘겨받은 사람에게 기기 연결을 만들지 않는다")
                .isZero();

        pairs.release(owner, APPLE, List.of());
        assertThat(exists(imported.id())).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_event_links l JOIN schedules s ON s.id = l.schedule_id"
                                + " WHERE s.user_id = ? AND s.deleted_at IS NULL",
                        Integer.class,
                        owner))
                .as("끄면 살아 있는 일정의 짝이 남지 않는다(동기화가 지운 사본의 이음은 되살리기용으로 남는다)")
                .isZero();
    }

    /** 이음 표는 제공자 목록에 있는 기기 캘린더의 짝만 받는다. 모르는 제공자의 짝은 저장되지 않고 거절된다. */
    @Test
    void rejectsAPairWithAProviderThatIsNotInTheCatalog() {
        assertThatThrownBy(() -> schedules.save(Schedule.create(owner, pairedWith("no_such_calendar", "X-1"))))
                .hasMessageContaining("no_such_calendar");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM schedules WHERE user_id = ?", Integer.class, owner))
                .isZero();
    }

    @Test
    void keepsTheDirectionOfThePairThroughSaveAndUpdate() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule exported = schedules.save(Schedule.create(owner, unpaired()));
        schedules.update(exported.id(), owner, current -> current.applying(pairing("EK-2", false)));

        assertThat(schedules
                        .findByIdAndUserId(imported.id(), owner)
                        .orElseThrow()
                        .externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-1", true));
        assertThat(schedules
                        .findByIdAndUserId(exported.id(), owner)
                        .orElseThrow()
                        .externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-2", false));

        schedules.update(imported.id(), owner, current -> current.applying(pairing(null, true)));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM calendar_event_links WHERE schedule_id = ?",
                        Integer.class,
                        imported.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT source FROM schedules WHERE id = ?", String.class, imported.id()))
                .as("짝을 풀어도 출처는 남는다")
                .isEqualTo("CALENDAR");
    }

    @Test
    void listsOnlyOwnedPairsOfTheProviderInIdOrderAndTellsWhichAreShared() {
        Schedule first = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule second = schedules.save(Schedule.create(owner, paired("EK-2")));
        schedules.save(Schedule.create(owner, unpaired()));
        schedules.save(Schedule.create(owner, pairedWith("google_calendar", "G-1")));
        schedules.save(Schedule.create(other, paired("EK-3")));
        join(second.id(), other);

        List<Pair> listed = pairs.page(owner, APPLE, Optional.empty(), 10);

        assertThat(listed)
                .containsExactly(new Pair(first.id(), "EK-1", true, false), new Pair(second.id(), "EK-2", true, true));
    }

    @Test
    void continuesAfterTheGivenIdAndStopsAtTheLimit() {
        List<UUID> ids = List.of(
                        schedules.save(Schedule.create(owner, paired("EK-1"))),
                        schedules.save(Schedule.create(owner, paired("EK-2"))),
                        schedules.save(Schedule.create(owner, paired("EK-3"))))
                .stream()
                .map(Schedule::id)
                .sorted()
                .toList();

        assertThat(pairs.page(owner, APPLE, Optional.empty(), 2))
                .extracting(Pair::scheduleId)
                .containsExactly(ids.get(0), ids.get(1));
        assertThat(pairs.page(owner, APPLE, Optional.of(ids.get(1)), 2))
                .extracting(Pair::scheduleId)
                .containsExactly(ids.get(2));
    }

    @Test
    void releaseDeletesImportedAndListedCopiesKeepingWhatHangsOnThemAndUnpairsTheRest() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule sharedImported = schedules.save(Schedule.create(owner, paired("EK-2")));
        join(sharedImported.id(), other);
        Schedule oldCopy = exported("EK-3");
        Schedule exported = exported("EK-4");
        long exportedVersion = version(exported.id());
        jdbc.update(
                "INSERT INTO schedule_completions (schedule_id, occurred_on) VALUES (?, DATE '2026-09-28')",
                imported.id());

        Release release = pairs.release(owner, APPLE, List.of(oldCopy.id()));

        assertThat(exists(imported.id())).isFalse();
        assertThat(exists(sharedImported.id())).isFalse();
        assertThat(exists(oldCopy.id())).isFalse();
        assertThat(count("schedule_members", sharedImported.id()))
                .as("지움 표시라 멤버 줄은 남는다")
                .isEqualTo(1);
        assertThat(count("schedule_completions", imported.id()))
                .as("체크 기록도 남는다")
                .isEqualTo(1);
        assertThat(count("calendar_event_links", imported.id()))
                .as("동기화로 지운 사본은 짝을 남긴다 — 다시 켜면 같은 id로 되살린다")
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT deleted_via FROM schedules WHERE id = ?", String.class, imported.id()))
                .isEqualTo("SYNC");
        assertThat(pairs.page(owner, APPLE, Optional.empty(), 10))
                .as("남은 짝은 앱에 보이지 않는다")
                .isEmpty();

        Schedule kept = schedules.findByIdAndUserId(exported.id(), owner).orElseThrow();
        assertThat(kept.externalCalendar()).isEqualTo(ExternalCalendarLink.none());
        assertThat(version(exported.id())).as("unpairing is an edit").isGreaterThan(exportedVersion);

        assertThat(release.deleted()).isEqualTo(3);
        assertThat(release.deletedShared()).isEqualTo(1);
        assertThat(release.unpaired()).isEqualTo(1);
        assertThat(release.pairedScheduleIds())
                .containsExactlyElementsOf(
                        List.of(imported.id(), sharedImported.id(), oldCopy.id(), exported.id()).stream()
                                .sorted()
                                .toList());
    }

    /**
     * 끄고 다시 켜면 같은 바깥 일정은 같은 일정으로 돌아온다(되살리기). 되살리지 않고 다른 일정에 그 짝을 적어도 막히지 않는다 — 짝이
     * 살아 있는 일정으로 옮겨 간다. 사람이 지운 일정은 짝이 풀려 되살아나지 않는다.
     */
    @Test
    void syncOffThenOnBringsTheSameCopiesBack() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule other = schedules.save(Schedule.create(owner, paired("EK-2")));
        Schedule removedByUser = schedules.save(Schedule.create(owner, paired("EK-3")));
        schedules.deleteById(
                removedByUser.id(),
                com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion.by(
                        owner, com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia.APP));
        pairs.release(owner, APPLE, List.of());

        List<Schedule> revived = schedules.reviveSyncDeleted(
                owner,
                List.of(
                        new ExternalCalendarLink(APPLE, "EK-1"),
                        new ExternalCalendarLink(APPLE, "EK-3"),
                        new ExternalCalendarLink(APPLE, "EK-9")));

        assertThat(revived).extracting(Schedule::id).containsExactly(imported.id());
        assertThat(schedules.findByExternalCalendar(owner, new ExternalCalendarLink(APPLE, "EK-1")))
                .get()
                .extracting(Schedule::id)
                .isEqualTo(imported.id());
        assertThat(exists(removedByUser.id())).isFalse();
        Schedule moved = schedules.save(Schedule.create(owner, paired("EK-2")));
        assertThat(moved.externalCalendar()).isEqualTo(new ExternalCalendarLink(APPLE, "EK-2", true));
        assertThat(schedules.reviveSyncDeleted(owner, List.of(new ExternalCalendarLink(APPLE, "EK-2"))))
                .as("짝을 가져간 뒤에는 옛 사본이 되살아나지 않는다")
                .isEmpty();
        assertThat(exists(other.id())).isFalse();
    }

    /** 기기가 보낸 목록은 서버의 사실보다 넓어질 수 없다. 남의 일정·짝 없는 일정·다른 제공자의 짝은 그대로 둔다. */
    @Test
    void releaseSkipsListedIdsThatAreNotThisAccountsPairsWithTheProvider() {
        Schedule theirs = schedules.save(Schedule.create(other, paired("EK-1")));
        Schedule unpairedMine = schedules.save(Schedule.create(owner, unpaired()));
        Schedule google = schedules.save(Schedule.create(owner, pairedWith("google_calendar", "G-1")));

        Release release = pairs.release(owner, APPLE, List.of(theirs.id(), unpairedMine.id(), google.id()));

        assertThat(release.deleted()).isZero();
        assertThat(release.unpaired()).isZero();
        assertThat(release.pairedScheduleIds()).isEmpty();
        assertThat(schedules.findByIdAndUserId(theirs.id(), other).orElseThrow().externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-1", true));
        assertThat(exists(unpairedMine.id())).isTrue();
        assertThat(schedules.findByIdAndUserId(google.id(), owner).orElseThrow().externalCalendar())
                .isEqualTo(new ExternalCalendarLink("google_calendar", "G-1", true));
    }

    /** 사용자 경로의 삭제가 막는 읽기 전용 일정(서버가 가져온 것)은 목록에 있어도 지우지 않고 짝만 푼다. */
    @Test
    void releaseOnlyUnpairsAReadOnlyScheduleEvenWhenListed() {
        Schedule naver = schedules.save(Schedule.imported(
                owner,
                new ImportedScheduleContent("미용실", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver_calendar", null, null, "evt-1")));
        schedules.update(naver.id(), owner, current -> current.applying(pairing("EK-9", false)));

        Release release = pairs.release(owner, APPLE, List.of(naver.id()));

        assertThat(release.deleted()).isZero();
        assertThat(release.unpaired()).isEqualTo(1);
        assertThat(schedules.findByIdAndUserId(naver.id(), owner).orElseThrow().externalCalendar())
                .isEqualTo(ExternalCalendarLink.none());
    }

    /** 끄기는 한 트랜잭션이다. 정리가 부르는 쪽의 트랜잭션에 들어가야 그쪽이 되돌릴 때 함께 되돌려진다. */
    @Test
    void releaseJoinsTheCallersTransaction() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule exported = exported("EK-2");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            pairs.release(owner, APPLE, List.of());
            status.setRollbackOnly();
        });

        assertThat(exists(imported.id())).isTrue();
        assertThat(schedules
                        .findByIdAndUserId(exported.id(), owner)
                        .orElseThrow()
                        .externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-2", false));
    }

    private Schedule exported(String eventId) {
        Schedule mine = schedules.save(Schedule.create(owner, unpaired()));
        return schedules
                .update(mine.id(), owner, current -> current.applying(pairing(eventId, false)))
                .orElseThrow();
    }

    private Schedule teamSchedule(UUID by) {
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
        Schedule saved = schedules.save(Schedule.create(by, unpaired()));
        jdbc.update(
                "UPDATE schedules SET team_id = ?, team_audience = 'SELECTED', team_apply_open = TRUE,"
                        + " team_category_type = 'PLAIN', team_participants_can_edit = TRUE WHERE id = ?",
                team,
                saved.id());
        return saved;
    }

    private void join(UUID scheduleId, UUID userId) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', NOW())",
                scheduleId,
                userId);
    }

    /** 살아 있는 일정인가. 지운 일정은 행이 남는다. */
    private boolean exists(UUID scheduleId) {
        return jdbc.queryForObject(
                        "SELECT count(*) FROM schedules WHERE id = ? AND deleted_at IS NULL", Integer.class, scheduleId)
                > 0;
    }

    private int count(String table, UUID scheduleId) {
        String column = table.equals("schedules") ? "id" : "schedule_id";
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, scheduleId);
    }

    private long version(UUID scheduleId) {
        return jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, scheduleId);
    }

    private static NewSchedule paired(String eventId) {
        return pairedWith(APPLE, eventId);
    }

    private static NewSchedule pairedWith(String provider, String eventId) {
        return new NewSchedule(
                "병원",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                new ExternalCalendarLink(provider, eventId));
    }

    private static NewSchedule unpaired() {
        return new NewSchedule("회의", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static ScheduleUpdate pairing(String eventId, boolean clear) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                false,
                new ExternalCalendarLink(eventId == null ? null : APPLE, eventId),
                clear);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사용자-" + id);
        return id;
    }
}
