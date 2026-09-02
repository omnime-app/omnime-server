package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 제안 저장소에서 <b>목록을 좁히는 조건</b>만 따로 본다 — 묶음으로 넓히는 두 질의, 상태로 거르는 질의,
 * 대상 링크의 키.
 *
 * <p>세 조건 모두 인자가 컬렉션이라 <b>빈 컬렉션</b>이 첫 번째 경계다. 그대로 내려보내면
 * {@code IN ()}이 되어 SQL 문법부터 깨지므로, 여는 대신 닫는지를 실제 Postgres에서 확인한다. 두 번째
 * 경계는 소유자다 — 묶음 id는 우리가 만든 값이라 남의 것과 겹칠 일이 없어 보이지만, 겹치지 않는다는
 * 근거가 조건에 있어야지 값의 성질에 있으면 안 된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleProposalBoundaryTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private ScheduleProposalJpaRepository proposalJpaRepository;

    @Autowired
    private InterpretationAssetJpaRepository sourceAssetJpaRepository;

    @Autowired
    private InterpretationTargetCandidateJpaRepository targetCandidateJpaRepository;

    @Autowired
    private InterpretationTargetJpaRepository targetJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ScheduleProposalRepository proposals;
    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        proposals = new JpaScheduleProposalRepository(
                proposalJpaRepository, sourceAssetJpaRepository, targetCandidateJpaRepository, targetJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
    }

    /** 물어볼 제안이 하나도 없을 때 질의를 열지 않는다. {@code IN ()}은 SQL 문법부터 깨진다. */
    @Test
    void asksNothingWhenNoIdIsGiven() {
        proposals.save(pending(null));

        assertThat(proposals.findGroupMembers(userId, List.of())).isEmpty();
        assertThat(proposals.countGroupMembers(userId, List.of())).isEmpty();
    }

    /**
     * 묶음이 없는 제안은 <b>혼자서 하나</b>다. 0을 돌려주면 기록에 "일정 0건"이 뜨고, 사용자는 분명히
     * 만들어진 일정을 못 찾는다. 세러 갈 곳이 없다는 것과 없다는 것은 다르다.
     */
    @Test
    void countsALoneProposalAsOneNotZero() {
        ScheduleProposal alone = proposals.save(pending(null));

        assertThat(proposals.countGroupMembers(userId, List.of(alone.id()))).containsExactly(Map.entry(alone.id(), 1L));
        assertThat(proposals.findGroupMembers(userId, List.of(alone.id())))
                .extracting(ScheduleProposal::id)
                .containsExactly(alone.id());
    }

    /**
     * 잡은 결과를 하나만 가리키므로(컬럼이 하나다) 거기서 묶음으로 넓히지 않으면 사진 한 장에서 나온
     * 다섯 건 중 한 건만 보인다. 넓힌 결과에는 <b>처음 준 제안 자신도</b> 들어 있어야 한다.
     */
    @Test
    void widensFromOneMemberToTheWholeGroup() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        ScheduleProposal second = proposals.save(pending(groupId));
        ScheduleProposal third = proposals.save(pending(groupId));

        assertThat(proposals.findGroupMembers(userId, List.of(second.id())))
                .extracting(ScheduleProposal::id)
                .containsExactlyInAnyOrder(first.id(), second.id(), third.id());
        assertThat(proposals.countGroupMembers(userId, List.of(second.id())))
                .containsExactly(Map.entry(second.id(), 3L));
    }

    /**
     * 묶음 id로 넓히는 질의에 <b>소유 조건이 함께 걸려 있어야 한다.</b> 묶음 id가 우리가 만든 무작위
     * 값이라 남의 것과 겹칠 일이 없다는 것은 값의 성질이지 질의의 성질이 아니다 — 근거가 조건에 없으면
     * 어느 날 묶음 id를 클라이언트가 준 값으로 바꾸는 순간 남의 제안이 통째로 새어 나간다.
     */
    @Test
    void keepsAnotherUsersProposalOutOfTheSameGroup() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal mine = proposals.save(pending(groupId));
        UUID stranger = insertUser();
        insertProposal(stranger, groupId);

        assertThat(proposals.findGroupMembers(userId, List.of(mine.id())))
                .extracting(ScheduleProposal::id)
                .containsExactly(mine.id());
        assertThat(proposals.countGroupMembers(userId, List.of(mine.id())))
                .as("남의 줄까지 세면 화면에 없는 건수가 뜬다")
                .containsExactly(Map.entry(mine.id(), 1L));
    }

    /**
     * 기록 한 페이지에는 같은 묶음의 잡이 여러 줄 들어올 수 있다. 두 질의(씨앗, 묶음)에 같은 제안이
     * 모두 걸리므로 <b>합칠 때 한 번만 남아야</b> 한다 — 그러지 않으면 인박스에 같은 제안이 두 번 뜬다.
     */
    @Test
    void doesNotRepeatAProposalThatBothQueriesFind() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        ScheduleProposal second = proposals.save(pending(groupId));

        assertThat(proposals.findGroupMembers(userId, List.of(first.id(), second.id(), first.id())))
                .extracting(ScheduleProposal::id)
                .containsExactlyInAnyOrder(first.id(), second.id());
    }

    /**
     * 한 페이지에 묶인 요청과 혼자인 요청이 섞여 온다. 묶음 id 목록이 비지 않았다는 이유로 혼자인
     * 제안이 결과에서 빠지거나, 반대로 묶음 질의를 아예 열지 않아 묶인 쪽이 한 건만 보이면 안 된다.
     */
    @Test
    void mixesAGroupedAndALoneProposalInOneCall() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal grouped = proposals.save(pending(groupId));
        ScheduleProposal sibling = proposals.save(pending(groupId));
        ScheduleProposal alone = proposals.save(pending(null));

        assertThat(proposals.findGroupMembers(userId, List.of(grouped.id(), alone.id())))
                .extracting(ScheduleProposal::id)
                .containsExactlyInAnyOrder(grouped.id(), sibling.id(), alone.id());
        assertThat(proposals.countGroupMembers(userId, List.of(grouped.id(), alone.id())))
                .containsOnly(Map.entry(grouped.id(), 2L), Map.entry(alone.id(), 1L));
    }

    /**
     * 남의 id가 섞여 와도 오류가 아니라 <b>빠질 뿐</b>이다. 기록 한 페이지가 통째로 실패하는 것보다
     * 그 한 줄이 안 보이는 편이 낫고, 없는 id와 남의 id를 구분해 알려 주면 존재 여부가 새어 나간다.
     */
    @Test
    void silentlyDropsAnIdThatIsNotTheirs() {
        ScheduleProposal mine = proposals.save(pending(null));
        UUID stranger = insertUser();
        UUID strangersProposal = insertProposal(stranger, null);

        assertThat(proposals.findGroupMembers(userId, List.of(mine.id(), strangersProposal, UUID.randomUUID())))
                .extracting(ScheduleProposal::id)
                .containsExactly(mine.id());
        assertThat(proposals.countGroupMembers(userId, List.of(mine.id(), strangersProposal)))
                .containsExactly(Map.entry(mine.id(), 1L));
    }

    /**
     * 상태로 거르는 목록은 그 상태만 본다. 인박스는 {@code PENDING}만 그리므로 여기가 새면 이미
     * 처리한 제안이 다시 확인 대상으로 올라온다. 해당하는 제안이 없으면 빈 목록이지 {@code null}이 아니다.
     */
    @Test
    void listsOnlyTheAskedStatus() {
        ScheduleProposal waiting = proposals.save(pending(null));
        ScheduleProposal resolved = proposals.save(pending(null));
        proposals.save(resolved.accepted());

        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .extracting(ScheduleProposal::id)
                .containsExactly(waiting.id());
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.ACCEPTED))
                .extracting(ScheduleProposal::id)
                .containsExactly(resolved.id());
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.REJECTED))
                .isEmpty();
    }

    /**
     * <b>정렬의 동점 처리.</b> {@code created_at}은 DB 기본값({@code NOW()})으로 채워지고
     * {@code NOW()}는 트랜잭션 시작 시각이라, 사진 한 장에서 나온 제안들처럼 <b>한 트랜잭션에서 함께
     * 저장된 줄은 시각이 전부 같다.</b> 그때 무엇이 위에 오는지를 정하는 두 번째 키가 없으면 인박스의
     * 차례가 매 조회마다 달라질 수 있다 — 제안 id는 UUIDv7이라 값 자체가 생성 순서이므로 그것이
     * 그대로 두 번째 키가 된다.
     *
     * <p><b>지금은 잠복해 있다.</b> 해석이 제안을 하나씩 따로 저장하고 그 각각이 자기 트랜잭션이라
     * 시각이 마이크로초 단위로 갈린다. 묶음 저장을 한 트랜잭션으로 묶는 순간 — 사진 한 장에서 나온
     * 다섯 건을 원자적으로 남기려는 지극히 자연스러운 변경이다 — 그 다섯 줄이 전부 동점이 되고, 인박스
     * 차례는 정렬이 아니라 물리적 저장 순서가 정한다.
     */
    @Test
    void ordersTheNewestFirstEvenWhenTheProposalsShareTheirCreatedAt() {
        List<ScheduleProposal> sameInstant = transactions.execute(status -> {
            UUID groupId = UUID.randomUUID();
            return List.of(
                    proposals.save(pending(groupId)),
                    proposals.save(pending(groupId)),
                    proposals.save(pending(groupId)),
                    proposals.save(pending(groupId)));
        });

        assertThat(distinctCreatedAtCount())
                .as("한 트랜잭션에서 저장된 제안은 created_at이 전부 같다 — 동점을 만드는 조건이 실제로 성립했다")
                .isEqualTo(1L);
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .extracting(ScheduleProposal::id)
                .containsExactlyElementsOf(
                        sameInstant.stream().map(ScheduleProposal::id).toList().reversed());
    }

    private long distinctCreatedAtCount() {
        return transactions.execute(status -> ((Number) entityManager
                        .createNativeQuery("SELECT COUNT(DISTINCT created_at) FROM interpretations WHERE user_id = :id")
                        .setParameter("id", userId)
                        .getSingleResult())
                .longValue());
    }

    /**
     * 대상 링크의 키는 {@code (interpretation_id, schedule_id)}다. 같은 일정을 두 번 실어 보내도 링크는
     * 한 줄뿐이고, 그러면 <b>저장이 돌려준 목록과 다시 읽은 목록이 어긋난다.</b> 어긋난다는 사실 자체를
     * 못박아 둔다 — 수락 경로가 대상마다 한 번씩 조치를 적용하므로, 여기서 두 줄이 살아 있으면 같은
     * 일정이 두 번 바뀐다.
     */
    @Test
    void collapsesATargetThatWasNamedTwiceIntoOneLink() {
        UUID target = insertSchedule("월요일 회의");

        ScheduleProposal saved = proposals.save(mutation(List.of(target, target)));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetScheduleIds())
                .containsExactly(target);
    }

    private ScheduleProposal pending(UUID groupId) {
        ScheduleDraft draft =
                new ScheduleDraft("스터디", START_AT, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                groupId,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "오늘부터 오후 4시 스터디 매주",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private ScheduleProposal mutation(List<UUID> targetScheduleIds) {
        ScheduleDraft draft =
                new ScheduleDraft("회의", START_AT, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                null,
                ProposalType.UPDATE,
                targetScheduleIds,
                List.of(),
                targetScheduleIds.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : null,
                0.9,
                false,
                "회의 4시로 미뤄줘",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private UUID insertProposal(UUID ownerId, UUID groupId) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretations (
                            id, user_id, group_id, type, status, confidence, truncated,
                            proposed_title, proposed_start_at, proposed_recurrence)
                        VALUES (:id, :userId, :groupId, 'CREATE', 'PENDING', 0.9, FALSE,
                            '남의 스터디', :startAt, 'NONE')""")
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .setParameter("groupId", groupId)
                .setParameter("startAt", START_AT)
                .executeUpdate());
        return id;
    }

    private UUID insertSchedule(String title) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (
                            id, user_id, title, start_at, end_at, all_day, timezone, status, source)
                        VALUES (:id, :userId, :title, :startAt, :endAt, FALSE, 'Asia/Seoul', 'ACTIVE', 'AI')""")
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("title", title)
                .setParameter("startAt", START_AT)
                .setParameter("endAt", START_AT.plusHours(1))
                .executeUpdate());
        return id;
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}
