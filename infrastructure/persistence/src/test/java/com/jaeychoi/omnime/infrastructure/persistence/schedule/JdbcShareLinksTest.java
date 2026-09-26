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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ChangeShareLinkRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkTokens;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareSeatsFullException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 초대 링크를 실제 Postgres에 건다. 목으로는 볼 수 없는 것 — <b>동시에 들어오는 사람이 자리를 넘지 않는지</b>(일정 행 잠금),
 * 두 일정에서 동시에 공유를 시작해도 공유 중인 일정 수를 넘지 않는지(소유자 단위 잠금), 토큰이 원문으로 남지 않는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcShareLinksTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final Duration HOUR = Duration.ofHours(1);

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
    private JdbcShareLinks links;
    private ResolveScheduleAccess access;
    private UUID owner;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        links = new JdbcShareLinks(named, transactions, cipher);
        access = new ResolveScheduleAccess(new JdbcScheduleMembers(named, transactions));
        owner = user();
    }

    @AfterEach
    void cleanUp() {
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    /** 자리 3개에 열 사람이 한꺼번에 누르면 셋만 들어오고 일곱은 "다 찼어요"를 받는다. */
    @Test
    void letsNoMorePeopleInThanTheSeatsWhenTheyAllJoinAtOnce() throws Exception {
        Schedule meeting = meeting();
        String token = create(new SharingAllowance(10, 3, List.of(HOUR), 1))
                .create(owner, meeting.id(), ScheduleRole.EDITOR, null)
                .token();
        AcceptShareLink accept = new AcceptShareLink(links, ownerId -> allowance(3), clock);
        List<UUID> joiners = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            joiners.add(user());
        }

        List<Object> results = together(joiners.stream()
                .map(joiner -> (Callable<Object>) () -> accept.accept(joiner, token))
                .toList());

        assertThat(results).filteredOn(AcceptedShareLink.class::isInstance).hasSize(3);
        assertThat(results)
                .filteredOn(ShareSeatsFullException.class::isInstance)
                .hasSize(7);
        assertThat(memberCount(meeting.id())).isEqualTo(3);
    }

    /** 같은 사람이 두 기기로 동시에 눌러도 한 번만 들어온다. */
    @Test
    void joinsOnceWhenTheSamePersonTapsTwiceAtOnce() throws Exception {
        Schedule meeting = meeting();
        String token = create(allowance(3))
                .create(owner, meeting.id(), ScheduleRole.VIEWER, null)
                .token();
        AcceptShareLink accept = new AcceptShareLink(links, ownerId -> allowance(3), clock);
        UUID friend = user();

        List<Object> results =
                together(List.of(() -> accept.accept(friend, token), () -> accept.accept(friend, token)));

        assertThat(results)
                .extracting(result -> ((AcceptedShareLink) result).joined())
                .containsExactlyInAnyOrder(true, false);
        assertThat(memberCount(meeting.id())).isEqualTo(1);
    }

    /** 두 일정에서 동시에 첫 링크를 만들어도 공유 중인 일정 수(1)를 넘지 않는다. */
    @Test
    void startsNoMoreSharedSchedulesThanAllowedWhenTwoStartAtOnce() throws Exception {
        Schedule first = meeting();
        Schedule second = meeting();
        CreateShareLink create = create(new SharingAllowance(1, 3, List.of(HOUR), 1));

        List<Object> results = together(List.of(
                () -> create.create(owner, first.id(), ScheduleRole.EDITOR, null),
                () -> create.create(owner, second.id(), ScheduleRole.EDITOR, null)));

        assertThat(results).filteredOn(IssuedShareLink.class::isInstance).hasSize(1);
        assertThat(results)
                .filteredOn(PlanLimitExceededException.class::isInstance)
                .hasSize(1);
    }

    /** 공유 버튼을 두 기기로 동시에 눌러도 링크는 하나다. 권한을 바꿔도 같은 링크다. */
    @Test
    void makesOneLinkWhenTheShareButtonIsTappedTwiceAtOnceAndChangesItsRoleInPlace() throws Exception {
        Schedule meeting = meeting();
        CreateShareLink create = create(allowance(3));

        List<Object> results =
                together(List.of(() -> create.share(owner, meeting.id()), () -> create.share(owner, meeting.id())));

        assertThat(results)
                .extracting(result -> ((IssuedShareLink) result).token())
                .containsOnly(((IssuedShareLink) results.getFirst()).token());
        IssuedShareLink issued = (IssuedShareLink) results.getFirst();
        IssuedShareLink changed = new ChangeShareLinkRole(access, links, clock)
                .change(owner, meeting.id(), issued.link().id(), ScheduleRole.EDITOR);
        assertThat(changed.token()).isEqualTo(issued.token());
        assertThat(links.findByTokenHash(ShareLinkTokens.hash(issued.token()))
                        .orElseThrow()
                        .role())
                .isEqualTo(ScheduleRole.EDITOR);
    }

    /** 토큰은 해시와 암호문으로만 남고, 소유자에게는 풀어서 다시 보여 준다. */
    @Test
    void keepsNoPlainTokenButShowsItBackToTheOwner() {
        Schedule meeting = meeting();
        IssuedShareLink issued = create(allowance(3)).create(owner, meeting.id(), ScheduleRole.EDITOR, null);

        String stored = jdbc.queryForObject(
                "SELECT encode(token_hash, 'hex') || encode(token_enc, 'escape') FROM schedule_share_links WHERE id = ?",
                String.class,
                issued.link().id());
        assertThat(stored).doesNotContain(issued.token());
        assertThat(links.findByTokenHash(ShareLinkTokens.hash(issued.token()))).contains(issued.link());
        assertThat(links.liveLinksOf(meeting.id(), NOW))
                .extracting(IssuedShareLink::token)
                .containsExactly(issued.token());
        assertThat(links.liveLinksOf(meeting.id(), NOW.plus(HOUR))).isEmpty();
    }

    @Test
    void revokesOnceAndForgetsLinksLongAfterTheyEnded() {
        Schedule meeting = meeting();
        IssuedShareLink issued = create(allowance(3)).create(owner, meeting.id(), ScheduleRole.EDITOR, null);

        assertThat(links.locked(
                        meeting.id(), locked -> locked.revoke(issued.link().id(), NOW)))
                .contains(true);
        assertThat(links.locked(
                        meeting.id(), locked -> locked.revoke(issued.link().id(), NOW)))
                .contains(false);
        assertThat(links.deleteEndedBefore(NOW)).isZero();
        assertThat(links.deleteEndedBefore(NOW.plus(Duration.ofDays(8)))).isEqualTo(1);
        assertThat(links.locked(UUID.randomUUID(), locked -> true)).isEmpty();
    }

    @Test
    void goesWithTheScheduleWhenItIsDeleted() {
        Schedule meeting = meeting();
        IssuedShareLink issued = create(allowance(3)).create(owner, meeting.id(), ScheduleRole.EDITOR, null);

        schedules.deleteById(meeting.id());

        assertThat(links.findByTokenHash(ShareLinkTokens.hash(issued.token()))).isEmpty();
    }

    private CreateShareLink create(SharingAllowance allowance) {
        return new CreateShareLink(access, links, ownerId -> allowance, clock);
    }

    private static SharingAllowance allowance(int seats) {
        return new SharingAllowance(10, seats, List.of(HOUR), 1);
    }

    /** 모두 준비된 뒤 한꺼번에 출발시킨다. 던진 예외는 결과로 돌려준다. */
    private static List<Object> together(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (RuntimeException failure) {
                        return failure;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private Schedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        "주간 회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of())));
    }

    private int memberCount(UUID scheduleId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM schedule_members WHERE schedule_id = ?", Integer.class, scheduleId);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사람-" + id);
        users.add(id);
        return id;
    }
}
