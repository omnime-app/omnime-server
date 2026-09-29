package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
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

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkOptions;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ListMySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharingPage;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.SharingSummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 한 사람의 공유 목록을 실제 Postgres에 건다 — "공유 중"(사람이 있거나 켜진 링크가 있는 것)만 고르는지, 시작이 이른 순으로 커서가
 * 빠짐없이 잇는지, 숫자, 켜진 링크 모두 끄기, 탈퇴 정리.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcMySharingTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-09-28T09:00:00+09:00");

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

    @Autowired
    private DataCipher cipher;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<UUID> users = new ArrayList<>();
    private JpaScheduleRepository schedules;
    private JdbcMySharing sharing;
    private ListMySharing list;
    private CreateShareLink create;
    private UUID owner;
    private UUID friend;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        JdbcScheduleMembers members = new JdbcScheduleMembers(named, transactions);
        sharing = new JdbcMySharing(named, transactions);
        list = new ListMySharing(sharing, schedules, members, clock);
        create = new CreateShareLink(
                new ResolveScheduleAccess(members),
                new JdbcShareLinks(named, transactions, cipher),
                ownerId -> new SharingAllowance(
                        10,
                        3,
                        List.of(Duration.ofHours(1)),
                        1,
                        List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR),
                        false,
                        true),
                clock);
        owner = user("재용");
        friend = user("민수");
    }

    @AfterEach
    void cleanUp() {
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    /** 사람이 있는 일정, 링크만 켠 일정은 들고, 혼자 쓰는 일정과 링크가 끝난 일정은 빠진다. 시작이 이른 순이다. */
    @Test
    void listsOnlySharedSchedulesEarliestFirstAcrossPages() {
        Schedule later = save("나중", MONDAY.plusDays(3));
        Schedule past = save("지난", MONDAY.minusDays(10));
        Schedule linkOnly = save("링크만", MONDAY.plusDays(1));
        save("혼자", MONDAY);
        join(later, friend, "EDITOR");
        join(past, friend, "VIEWER");
        create.create(owner, linkOnly.id(), null, null);

        MySharingPage first = list.list(owner, ListMySharing.Side.OWNED, null, 2);
        MySharingPage second = list.list(owner, ListMySharing.Side.OWNED, first.nextCursor(), 2);

        assertThat(first.content())
                .extracting(shared -> shared.schedule().title())
                .containsExactly("지난", "링크만");
        assertThat(first.content().get(1).liveLinkCount()).isEqualTo(1);
        assertThat(first.content().getFirst().memberCount()).isEqualTo(1);
        assertThat(second.content())
                .extracting(shared -> shared.schedule().title())
                .containsExactly("나중");
        assertThat(second.hasNext()).isFalse();
    }

    @Test
    void listsWhatIReceivedWithMyRoleAndWhoSharedIt() {
        Schedule meeting = save("주간 회의", MONDAY);
        join(meeting, friend, "VIEWER");

        MySharedSchedule received = list.list(friend, ListMySharing.Side.RECEIVED, null, 5)
                .content()
                .getFirst();

        assertThat(received.schedule().title()).isEqualTo("주간 회의");
        assertThat(received.myRole()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(received.ownerName()).startsWith("재용");
        assertThat(list.list(owner, ListMySharing.Side.RECEIVED, null, 5).content())
                .isEmpty();
    }

    /** 끄기 전까지 켜 둔 링크(끝 시각 없음)도 켜진 링크로 세고, 모두 끄기에서 함께 꺼진다. */
    @Test
    void countsAndRevokesEveryLiveLinkAtOnce() {
        Schedule meeting = save("주간 회의", MONDAY);
        Schedule dinner = save("저녁", MONDAY.plusDays(1));
        join(meeting, friend, "EDITOR");
        create.create(owner, meeting.id(), null, null);
        create.create(owner, dinner.id(), new ShareLinkOptions(null, null, true, null, null, null));

        assertThat(list.summary(owner)).isEqualTo(new SharingSummary(2, 0, 2, 1));
        assertThat(list.summary(friend)).isEqualTo(new SharingSummary(0, 1, 0, 0));

        assertThat(list.revokeAllLinks(owner)).isEqualTo(2);
        assertThat(list.summary(owner))
                .as("a link-only schedule stops being shared")
                .isEqualTo(new SharingSummary(1, 0, 0, 1));
    }

    /** 탈퇴하면 만든 링크가 전부 지워지고(꺼진 것까지), 내 일정에서 사람들이 빠지고, 내가 함께하던 자리에서 나간다. */
    @Test
    void stopsEverySharingOfAWithdrawnPerson() {
        Schedule mine = save("내 일정", MONDAY);
        Schedule revoked = save("끈 링크", MONDAY);
        join(mine, friend, "EDITOR");
        create.create(owner, mine.id(), null, null);
        create.create(owner, revoked.id(), null, null);
        list.revokeAllLinks(owner);
        create.create(owner, mine.id(), null, null);
        UUID other = user("수진");
        Schedule theirs = schedules.save(Schedule.create(other, input("수진 일정", MONDAY)));
        join(theirs, owner, "VIEWER");

        sharing.forget(owner);
        sharing.forget(owner);

        assertThat(list.summary(owner)).isEqualTo(new SharingSummary(0, 0, 0, 0));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_share_links WHERE created_by = ?", Integer.class, owner))
                .as("every link the person made is gone, revoked ones too")
                .isZero();
        assertThat(list.summary(friend).receivedSchedules()).isZero();
        assertThat(list.summary(other).ownedSchedules())
                .as("other people's sharing stays apart from me")
                .isZero();
        assertThat(schedules.findByIdAndUserId(mine.id(), owner))
                .as("the schedule itself stays")
                .isPresent();
    }

    private Schedule save(String title, OffsetDateTime startAt) {
        return schedules.save(Schedule.create(owner, input(title, startAt)));
    }

    private static NewSchedule input(String title, OffsetDateTime startAt) {
        return new NewSchedule(title, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private void join(Schedule schedule, UUID userId, String role) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, ?, NOW())",
                schedule.id(),
                userId,
                role);
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        users.add(id);
        return id;
    }
}
