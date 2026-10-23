package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseUnmatched;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 제안 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다. 특히 진단
 * 기록 — 모델의 응답 원문은 우리 스키마를 벗어난 답일 때가 가장 보고 싶은 순간이라, 그런 값이
 * 컬럼에 들어가는지를 인메모리 페이크로는 증명할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleProposalPersistenceTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleProposalJpaRepository proposalJpaRepository;

    @Autowired
    private InterpretationAssetJpaRepository sourceAssetJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ScheduleProposalRepository proposals;

    @Autowired
    private InterpretationTargetCandidateJpaRepository targetCandidateJpaRepository;

    @Autowired
    private InterpretationTargetJpaRepository targetJpaRepository;

    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        proposals = new JpaScheduleProposalRepository(
                proposalJpaRepository, sourceAssetJpaRepository, targetCandidateJpaRepository, targetJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
    }

    /** 잘못 읽힌 제안의 원인을 나중에 좁힐 수 있는 유일한 증거다. 저장되지 않으면 영원히 사라진다. */
    @Test
    void storesTheModelNameAndTheRawResponseAlongsideThePromptVersion() {
        InterpretationTrace trace = new InterpretationTrace(
                "schedule-extraction-2026-08-31",
                "openai/gpt-4.1-mini-2025-04-14",
                "{\"title\":\"스터디\",\"startAt\":null,\"recurrence\":\"WEEKLY\",\"confidence\":0.6}");

        ScheduleProposal saved = proposals.save(pending(trace));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().trace())
                .isEqualTo(trace);
    }

    /**
     * 길 고르기를 탄 요청은 질문 넷과 추가 지시문의 판 이름을 이어 붙인다 — 64자 칸에 넣다가 운영에서 제안 저장이 실패했다(2026-10-17).
     */
    @Test
    void storesTheJoinedVersionsOfARoutedRequest() {
        InterpretationTrace trace = new InterpretationTrace(
                "route-action-2026-10-16+route-mixed-2026-10-16+route-kind-2026-10-16+route-repeat-2026-10-16"
                        + "+route-earlier-2026-10-16+create-plain-2026-10-16+create-repeat-2026-10-16",
                "typesafe/jev-1.13,google/gemini-2.5-flash-lite",
                "{}");

        ScheduleProposal saved = proposals.save(pending(trace));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().trace())
                .isEqualTo(trace);
    }

    /**
     * 응답 원문은 잘린 채로 들어오므로 유효한 JSON이 아닐 수 있다. 컬럼이 JSONB로 남아 있었다면
     * 모델이 이상하게 답한 바로 그 경우에 저장부터 실패했을 것이다.
     */
    @Test
    void storesAResponseThatIsNotValidJson() {
        InterpretationTrace trace = new InterpretationTrace("p", "m", "{\"title\":\"스터디\",\"startA…[truncated]");

        ScheduleProposal saved = proposals.save(pending(trace));

        assertThat(proposals
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .trace()
                        .rawResponse())
                .isEqualTo("{\"title\":\"스터디\",\"startA…[truncated]");
    }

    /**
     * 같은 입력에서 나온 제안들은 한 묶음으로 보여야 한다. 테이블을 나누지 않고 nullable 컬럼으로 둔
     * 선택이 실제 스키마에서 성립하는지 확인한다 — 한 건짜리 제안은 묶음 없이 그대로 저장된다.
     */
    @Test
    void roundTripsTheGroupAndTheTruncationFlag() {
        UUID groupId = UUID.randomUUID();
        ScheduleDraft draft = new ScheduleDraft(
                "국어", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);
        ScheduleProposal grouped = proposals.save(ScheduleProposal.pending(
                userId,
                groupId,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                true,
                "시간표",
                List.of(),
                draft,
                InterpretationTrace.unknown()));
        ScheduleProposal alone = proposals.save(pending(InterpretationTrace.unknown()));

        assertThat(proposals.findByIdAndUserId(grouped.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.groupId()).isEqualTo(groupId);
                    assertThat(found.truncated()).isTrue();
                });
        assertThat(proposals.findByIdAndUserId(alone.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.groupId()).isNull();
                    assertThat(found.truncated()).isFalse();
                });
    }

    /** 새 여정의 코스와 잘렸는지가 봉인한 칸을 거쳐 그대로 돌아온다. 시각·장소 없는 줄은 없는 채로다. */
    @Test
    void roundTripsTheCourseOfAnItinerary() {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-03T00:00:00+09:00");
        DraftCourse course = new DraftCourse(
                List.of(
                        new DraftCourseStop(LocalDate.of(2026, 10, 3), LocalTime.of(10, 0), "안목 카페", "안목"),
                        new DraftCourseStop(LocalDate.of(2026, 10, 7), null, "우도", null)),
                true);
        ScheduleDraft draft = new ScheduleDraft(
                "강릉",
                start,
                null,
                null,
                null,
                start.plusDays(2),
                true,
                null,
                null,
                null,
                DraftCategoryKind.ITINERARY,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                course);
        ScheduleProposal trip = proposals.save(ScheduleProposal.pending(
                userId,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "토요일부터 1박 2일 강릉",
                List.of(),
                draft,
                InterpretationTrace.unknown()));
        ScheduleProposal plain = proposals.save(pending(InterpretationTrace.unknown()));

        ScheduleDraft found =
                proposals.findByIdAndUserId(trip.id(), userId).orElseThrow().proposedSchedule();
        assertThat(found.kind()).isEqualTo(DraftCategoryKind.ITINERARY);
        assertThat(found.course()).isEqualTo(course);
        assertThat(proposals
                        .findByIdAndUserId(plain.id(), userId)
                        .orElseThrow()
                        .proposedSchedule()
                        .course())
                .isEqualTo(DraftCourse.none());
    }

    /**
     * 코스 고치기의 줄(가리킨 말·얹을 칸·맞춘 줄 id·그때 값), 건너뛴 줄과 까닭, 반영하기 직전의 코스가 봉인한 칸을 거쳐 그대로 돌아온다.
     * 몇째 날로만 말한 칸(여정을 고르기 전)도 그대로다.
     */
    @Test
    void roundTripsACourseEdit() {
        UUID trip = insertSchedule("강릉 여행");
        UUID cafe = UUID.randomUUID();
        CourseEdits edits = new CourseEdits(
                List.of(
                        CourseEdit.add(new CourseStopSet(null, 2, LocalTime.of(15, 0), "경포대", null)),
                        new CourseEdit(
                                CourseEdit.Kind.CHANGE,
                                new CourseStopWords("안목 카페", LocalDate.of(2026, 10, 3), null, null),
                                new CourseStopSet(null, null, LocalTime.of(11, 0), null, "안목해변"),
                                cafe,
                                new DraftCourseStop(LocalDate.of(2026, 10, 3), LocalTime.of(10, 0), "안목 카페", "안목")),
                        CourseEdit.remove(new CourseStopWords("초당 순두부", null, 2, null))),
                List.of(new CourseUnmatched(
                        CourseEdit.Kind.REMOVE,
                        new CourseStopWords("카페", null, null, LocalTime.of(15, 0)),
                        CourseUnmatched.Reason.MANY)),
                List.of(new CourseStopLine(cafe, LocalDate.of(2026, 10, 3), LocalTime.of(10, 0), "안목 카페", "안목")));
        ScheduleProposal saved = proposals.save(ScheduleProposal.pending(
                        userId,
                        null,
                        ProposalType.EDIT_COURSE,
                        List.of(trip),
                        List.of(),
                        ProposalReviewReason.COURSE_UNMATCHED,
                        0.9,
                        false,
                        "강릉 여행 코스 고쳐줘",
                        List.of(),
                        ScheduleDraft.empty(),
                        InterpretationTrace.unknown(),
                        List.of(),
                        StepEdits.none(),
                        null,
                        0,
                        edits)
                .accepted());

        ScheduleProposal found = proposals.findByIdAndUserId(saved.id(), userId).orElseThrow();

        assertThat(found.type()).isEqualTo(ProposalType.EDIT_COURSE);
        assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.COURSE_UNMATCHED);
        assertThat(found.courseEdits()).isEqualTo(edits);
        assertThat(proposals
                        .findByIdAndUserId(
                                proposals
                                        .save(pending(InterpretationTrace.unknown()))
                                        .id(),
                                userId)
                        .orElseThrow()
                        .courseEdits())
                .isEqualTo(CourseEdits.none());
    }

    /**
     * 날짜만 말한 변경은 시작 시각이 비어 있고 옮겨 갈 날짜만 든다. <b>그 날짜가 저장돼야</b> 수락
     * 시점에 무엇을 하려던 제안인지 알 수 있다 — 시각은 대상 일정이 알고 있지만 날짜는 여기밖에 없다.
     */
    @Test
    void roundTripsAnUpdateThatOnlyNamesADate() {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                null,
                LocalDate.of(2026, 9, 13),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        ScheduleProposal saved = proposals.save(ScheduleProposal.pending(
                userId,
                null,
                ProposalType.UPDATE,
                null,
                null,
                ProposalReviewReason.TARGET_NOT_FOUND,
                0.9,
                false,
                "회의 9월 13일로 옮겨줘",
                List.of(),
                draft,
                InterpretationTrace.unknown()));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().proposedSchedule())
                .satisfies(found -> {
                    assertThat(found.date()).isEqualTo(LocalDate.of(2026, 9, 13));
                    assertThat(found.startAt()).isNull();
                });
    }

    /**
     * 고쳐 말한 대기 제안은 {@code CORRECTED}로 옮기고 고친 제안을 가리킨다. 대기일 때만 옮긴다 — 이미 수락한 제안은 그대로다. 고친
     * 제안이 지워지면 링크만 빈다.
     */
    @Test
    void marksAPendingProposalCorrectedWithTheLinkOnlyWhilePending() {
        ScheduleProposal old = proposals.save(pending(InterpretationTrace.unknown()));
        ScheduleProposal fresh = proposals.save(pending(InterpretationTrace.unknown()));
        ScheduleProposal accepted = proposals.save(pending(InterpretationTrace.unknown()));
        proposals.compareAndSetStatus(accepted.id(), userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);

        assertThat(proposals.markCorrected(old.id(), userId, fresh.id())).isTrue();
        assertThat(proposals.markCorrected(old.id(), userId, fresh.id())).isFalse();
        assertThat(proposals.markCorrected(accepted.id(), userId, fresh.id())).isFalse();

        ScheduleProposal corrected =
                proposals.findByIdAndUserId(old.id(), userId).orElseThrow();
        assertThat(corrected.status()).isEqualTo(ProposalStatus.CORRECTED);
        assertThat(corrected.correctedById()).isEqualTo(fresh.id());
        assertThat(proposals
                        .findByIdAndUserId(accepted.id(), userId)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .extracting(ScheduleProposal::id)
                .containsExactly(fresh.id());

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretations WHERE id = :id")
                .setParameter("id", fresh.id())
                .executeUpdate());
        assertThat(proposals.findByIdAndUserId(old.id(), userId).orElseThrow().correctedById())
                .isNull();
    }

    /**
     * 대화의 한 턴이 대기 카드를 닫으면 거절과 닫은 요청이 한 문장으로 적힌다. 대기일 때만이고(수락한 것·남의 것·이미 닫은 것은 그대로),
     * 행 전체를 다시 쓰는 저장이 링크를 지우지 않는다. 요청 여럿이 닫은 카드는 한 번에 제목과 함께 읽히고, 요청이 지워지면 링크만 빈다.
     */
    @Test
    void dismissesAPendingCardWithItsRequestAndReadsThemPerRequest() {
        UUID dropping = insertJob(userId);
        UUID otherTurn = insertJob(userId);
        ScheduleProposal dentist = proposals.save(pending("치과"));
        ScheduleProposal eyes = proposals.save(pending("안과"));
        ScheduleProposal gym = proposals.save(pending("헬스"));
        ScheduleProposal accepted = proposals.save(pending("회의"));
        proposals.compareAndSetStatus(accepted.id(), userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);

        assertThat(proposals.markDismissed(dentist.id(), userId, dropping)).isTrue();
        assertThat(proposals.markDismissed(eyes.id(), userId, dropping)).isTrue();
        assertThat(proposals.markDismissed(gym.id(), userId, otherTurn)).isTrue();
        assertThat(proposals.markDismissed(dentist.id(), userId, otherTurn))
                .as("이미 닫았다")
                .isFalse();
        assertThat(proposals.markDismissed(accepted.id(), userId, dropping))
                .as("그사이 수락했다")
                .isFalse();
        UUID stranger = insertUser();
        assertThat(proposals.markDismissed(proposals.save(pending("남의 것")).id(), stranger, dropping))
                .as("남의 카드는 닫지 못한다")
                .isFalse();

        assertThat(proposals
                        .findByIdAndUserId(dentist.id(), userId)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REJECTED);
        assertThat(proposals
                        .findByIdAndUserId(accepted.id(), userId)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        // 거절된 행을 다시 저장해도(행 전체를 쓰는 길) 닫은 요청은 남는다.
        proposals.save(proposals.findByIdAndUserId(dentist.id(), userId).orElseThrow());
        assertThat(proposals.findDismissedBy(userId, List.of(dropping, otherTurn, UUID.randomUUID())))
                .containsOnlyKeys(dropping, otherTurn)
                .satisfies(dismissed -> {
                    assertThat(dismissed.get(dropping))
                            .containsExactly(
                                    new DismissedProposal(dentist.id(), "치과"), new DismissedProposal(eyes.id(), "안과"));
                    assertThat(dismissed.get(otherTurn)).containsExactly(new DismissedProposal(gym.id(), "헬스"));
                });
        assertThat(proposals.findDismissedBy(stranger, List.of(dropping))).isEmpty();
        assertThat(proposals.findDismissedBy(userId, List.of())).isEmpty();

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretation_jobs WHERE id = :id")
                .setParameter("id", otherTurn)
                .executeUpdate());
        assertThat(proposals.findDismissedBy(userId, List.of(otherTurn))).isEmpty();
        assertThat(proposals.findByIdAndUserId(gym.id(), userId).orElseThrow().status())
                .as("카드는 제 턴의 답으로 남는다")
                .isEqualTo(ProposalStatus.REJECTED);
    }

    private ScheduleProposal pending(String title) {
        return ScheduleProposal.pending(
                userId,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                title,
                List.of(),
                new ScheduleDraft(
                        title, START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown());
    }

    private UUID insertJob(UUID owner) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at)
                        VALUES (:id, :userId, 'text', 'RUNNING', NOW())
                        """)
                .setParameter("id", id)
                .setParameter("userId", owner)
                .executeUpdate());
        return id;
    }

    private ScheduleProposal pending(InterpretationTrace trace) {
        ScheduleDraft draft = new ScheduleDraft(
                "스터디", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.6,
                false,
                "오늘부터 오후 4시 스터디 매주",
                List.of(),
                draft,
                trace);
    }

    /**
     * 사진으로 만든 제안은 그 사진을 가리켜야 하고, 순서는 사용자가 고른 순서여야 한다. 링크 테이블에
     * {@code position}을 둔 이유가 이것이라 실제 스키마에서 확인한다.
     */
    @Test
    void roundTripsTheSourceAssetsInTheOrderTheUserPickedThem() {
        UUID first = insertAsset();
        UUID second = insertAsset();
        UUID third = insertAsset();

        ScheduleProposal saved = proposals.save(fromImages(List.of(third, first, second)));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().sourceAssetIds())
                .containsExactly(third, first, second);
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(found -> assertThat(found.sourceAssetIds()).containsExactly(third, first, second));
    }

    /** 텍스트만으로 만든 제안에는 링크가 없다. 빈 목록이지 null이 아니다. */
    @Test
    void aTextOnlyProposalHasNoSourceAssets() {
        ScheduleProposal saved = proposals.save(pending(InterpretationTrace.unknown()));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().sourceAssetIds())
                .isEmpty();
    }

    /**
     * 상태를 뒤집는 저장이 링크를 잃지 않아야 한다. 수락한 뒤에 원본으로 돌아갈 수 없다면 링크를 둔
     * 의미가 없다.
     */
    @Test
    void keepsTheSourceAssetsWhenTheProposalIsAccepted() {
        UUID assetId = insertAsset();
        ScheduleProposal saved = proposals.save(fromImages(List.of(assetId)));

        proposals.save(saved.accepted());

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().sourceAssetIds())
                .containsExactly(assetId);
    }

    /**
     * 자산이 지워지면 링크도 함께 사라진다(ON DELETE CASCADE). 제안 자체는 남아야 한다 — 사진이
     * 없어졌다고 인박스의 항목이 통째로 증발하면 안 된다.
     */
    @Test
    void dropsTheLinkButKeepsTheProposalWhenTheAssetIsDeleted() {
        UUID assetId = insertAsset();
        ScheduleProposal saved = proposals.save(fromImages(List.of(assetId)));

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM assets WHERE id = :id")
                .setParameter("id", assetId)
                .executeUpdate());

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow())
                .satisfies(found -> assertThat(found.sourceAssetIds()).isEmpty());
    }

    /** 제안이 지워지면 링크도 함께 사라진다. 고아 링크가 남으면 자산을 지울 수 없게 된다. */
    @Test
    void dropsTheLinkWhenTheProposalIsDeleted() {
        UUID assetId = insertAsset();
        ScheduleProposal saved = proposals.save(fromImages(List.of(assetId)));

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretations WHERE id = :id")
                .setParameter("id", saved.id())
                .executeUpdate());

        assertThat(sourceAssetJpaRepository.findByInterpretationIdOrderByPosition(saved.id()))
                .isEmpty();
    }

    /**
     * 변경·취소가 여러 일정을 가리킬 수 있다. 컬럼 하나였을 때는 담을 자리가 없어 첫 대상만 남았고,
     * 그러면 "이번 주 회의 전부 4시로"가 한 건만 옮긴다.
     */
    @Test
    void roundTripsEveryTargetInTheOrderTheUserPickedThem() {
        UUID first = insertSchedule("월요일 회의");
        UUID second = insertSchedule("수요일 회의");
        UUID third = insertSchedule("금요일 회의");

        ScheduleProposal saved = proposals.save(targeting(List.of(third, first, second)));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetScheduleIds())
                .containsExactly(third, first, second);
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(found -> assertThat(found.targetScheduleIds()).containsExactly(third, first, second));
    }

    /**
     * <b>취소는 대상을 지우고 나서 저장된다.</b> 그런데 링크가 살아 있는 일정을 가리키는 것이라
     * (외래 키가 {@code ON DELETE CASCADE}다), 방금 지운 id를 되살려 넣으려는 순간 제약이 막았다 —
     * 취소 수락이 통째로 500으로 끝났다.
     *
     * <pre>insert or update on table "interpretation_targets" violates foreign key constraint</pre>
     */
    @Test
    void savesAnAcceptedCancelAfterItsTargetIsAlreadyGone() {
        UUID target = insertSchedule("워크샵");
        ScheduleProposal pending = proposals.save(cancelling(List.of(target)));
        deleteSchedule(target);

        ScheduleProposal accepted = proposals.save(pending.accepted());

        assertThat(proposals.findByIdAndUserId(accepted.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.status()).isEqualTo(ProposalStatus.ACCEPTED);
                    assertThat(found.targetScheduleIds())
                            .as("지워진 일정을 가리키는 링크는 남을 자리가 없다")
                            .isEmpty();
                });
    }

    /**
     * 지운 일정의 사본과 기한이 반영된 취소와 함께 오가고, 되돌리면 REVERTED와 되돌린 때가 남는다. 사본은 사용자가
     * 쓴 글이라 봉인된 칸에 산다.
     */
    @Test
    void roundTripsWhatTheCancelDeletedAndItsUndo() {
        UUID target = insertSchedule("워크샵");
        ScheduleProposal pending = proposals.save(cancelling(List.of(target)));
        deleteSchedule(target);
        java.time.Instant until = java.time.Instant.parse("2026-10-01T00:00:00Z");
        UndoRecord undo = UndoRecord.of(List.of(new CancelledSchedule(target, "{\"title\":\"워크샵 비밀\"}")), until);

        ScheduleProposal accepted = proposals.save(pending.accepted().withUndo(undo));

        assertThat(proposals
                        .findByIdAndUserId(accepted.id(), userId)
                        .orElseThrow()
                        .undo())
                .isEqualTo(undo);
        byte[] sealed = (byte[]) entityManager
                .createNativeQuery("SELECT cancelled_copies_enc FROM interpretations WHERE id = :id")
                .setParameter("id", accepted.id())
                .getSingleResult();
        assertThat(new String(sealed, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("워크샵 비밀");

        java.time.Instant revertedAt = java.time.Instant.parse("2026-09-25T00:00:00Z");
        assertThat(proposals.compareAndSetStatus(
                        accepted.id(), userId, ProposalStatus.ACCEPTED, ProposalStatus.REVERTED))
                .isTrue();
        proposals.save(accepted.reverted(revertedAt));

        assertThat(proposals.findByIdAndUserId(accepted.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.status()).isEqualTo(ProposalStatus.REVERTED);
                    assertThat(found.undo().revertedAt()).isEqualTo(revertedAt);
                    assertThat(found.undo().undoableUntil()).isEqualTo(until);
                });
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.REVERTED))
                .hasSize(1);
    }

    /** 잘린 "전부" 취소가 남겨 둔 수가 오가고, 혼자였던 제안에 묶음을 씌우되 이미 있는 묶음은 건드리지 않는다. */
    @Test
    void roundTripsWhatAnEverythingCancelLeftAndGroupsItOnce() {
        UUID target = insertSchedule("회의");
        ScheduleReference thisWeek =
                new ScheduleReference(ReferenceScope.ALL, null, START_AT, START_AT.plusDays(7), null, null);
        ScheduleProposal saved = proposals.save(cancelling(List.of(target))
                .withTargetSearch(new TargetSearch(thisWeek, null, null, List.of(), false, null, Map.of(), 3)));

        assertThat(proposals
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .targetSearch()
                        .remainingCount())
                .isEqualTo(3);

        UUID group = UUID.randomUUID();
        proposals.assignGroup(saved.id(), userId, group);
        proposals.assignGroup(saved.id(), userId, UUID.randomUUID());

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().groupId())
                .as("먼저 씌운 묶음이 남는다")
                .isEqualTo(group);
    }

    /**
     * 최근 기록에서 짚은 대상을 사용자가 다른 일정으로 바꿔 지웠다. 짚었던 일정은 달력에 그대로 있으니 링크가 남으면
     * 기록이 지우지 않은 일정을 가리킨다.
     */
    @Test
    void dropsTheLinkOfTheRecentPickTheUserReplacedInAFinishedCancel() {
        UUID recent = insertSchedule("방금 만든 회의");
        UUID chosen = insertSchedule("실제로 지울 회의");
        ScheduleProposal pending = proposals.save(cancelling(List.of(recent))
                .withTargetSearch(new TargetSearch(
                        null, null, null, List.of(), false, null, Map.of(), 0, TargetPickedBy.RECENT_AI)));
        ScheduleProposal retargeted = pending.targeting(List.of(chosen), List.of(chosen));
        deleteSchedule(chosen);

        proposals.save(retargeted.accepted());

        assertThat(proposals
                        .findByIdAndUserId(pending.id(), userId)
                        .orElseThrow()
                        .targetScheduleIds())
                .as("지운 일정은 링크가 함께 사라졌고, 짚었던 일정은 대상이 아니다")
                .isEmpty();
    }

    /** 확인을 기다리는 취소의 대상은 아직 달력에 있다. 무엇을 지울지 보여주려면 그 링크가 필요하다. */
    @Test
    void keepsTheTargetOfACancelThatIsStillWaiting() {
        UUID target = insertSchedule("워크샵");

        ScheduleProposal saved = proposals.save(cancelling(List.of(target)));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetScheduleIds())
                .containsExactly(target);
    }

    /** 생성 제안에는 가리킬 것이 없다. 빈 목록이지 null이 아니다. */
    @Test
    void aCreateProposalHasNoTargets() {
        ScheduleProposal saved = proposals.save(pending(InterpretationTrace.unknown()));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetScheduleIds())
                .isEmpty();
    }

    /**
     * 사용자가 대상을 고르면 남은 후보는 뜻이 없다. 링크가 남아 있으면 인박스가 이미 정해진 제안에도
     * "고르세요"를 띄운다.
     */
    @Test
    void dropsTheCandidatesOnceTheUserHasPickedTheTargets() {
        UUID first = insertSchedule("월요일 회의");
        UUID second = insertSchedule("수요일 회의");
        ScheduleProposal offered = proposals.save(offering(List.of(first, second)));

        ScheduleProposal chosen = proposals.save(offered.targeting(List.of(first, second)));

        assertThat(proposals.findByIdAndUserId(chosen.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.targetScheduleIds()).containsExactly(first, second);
                    assertThat(found.targetCandidateIds()).isEmpty();
                });
    }

    /**
     * 대상 일정이 지워지면 링크도 함께 사라진다(ON DELETE CASCADE). 제안 자체는 남아야 한다 — 세 건 중
     * 한 건이 없어졌다고 인박스의 항목이 통째로 증발하면 안 된다.
     */
    @Test
    void dropsTheTargetLinkButKeepsTheProposalWhenTheScheduleIsDeleted() {
        UUID first = insertSchedule("월요일 회의");
        UUID second = insertSchedule("수요일 회의");
        ScheduleProposal saved = proposals.save(targeting(List.of(first, second)));

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM schedules WHERE id = :id")
                .setParameter("id", first)
                .executeUpdate());

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetScheduleIds())
                .containsExactly(second);
    }

    /**
     * 못 찾은 까닭·다시 찾을 조건·비슷한 일정이 그대로 돌아온다. 조건은 봉인된 JSON 한 칸이고, 비슷한 일정은
     * 고를 후보와 같은 링크 행에 깃발로 산다 — 둘이 섞여 돌아오면 앱이 "이 중 하나"와 "이 중에 있나요"를 가르지
     * 못한다.
     */
    @Test
    void roundTripsHowTheTargetWasSearched() {
        UUID weak = insertSchedule("필라테스");
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ONE, "PT", START_AT, START_AT.plusDays(1), "강남", false);
        TargetSearch search = new TargetSearch(
                reference,
                InterpretationOrigin.of("slack", "C-TEAM"),
                TargetNotFoundReason.NO_CLOSE_MATCH,
                List.of(weak));

        ScheduleProposal saved = proposals.save(mutation(List.of(), List.of()).withTargetSearch(search));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.targetSearch()).isEqualTo(search);
                    assertThat(found.targetCandidateIds())
                            .as("비슷한 일정은 고를 후보가 아니다")
                            .isEmpty();
                });
        assertThat(proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING))
                .singleElement()
                .extracting(ScheduleProposal::targetSearch)
                .isEqualTo(search);
    }

    /** 서버가 정해 둔 대상(분석한 일정)도 조건과 함께 오간다 — 다시 찾기가 찾지 않고 같은 일정을 보려면 있어야 한다. */
    @Test
    void roundTripsAFixedTarget() {
        UUID target = insertSchedule("고객사 미팅");
        TargetSearch search = new TargetSearch(ScheduleReference.fixed(target), null, null, List.of());

        ScheduleProposal saved =
                proposals.save(mutation(List.of(target), List.of()).withTargetSearch(search));

        ScheduleReference found = proposals
                .findByIdAndUserId(saved.id(), userId)
                .orElseThrow()
                .targetSearch()
                .reference();
        assertThat(found.scheduleId()).isEqualTo(target);
        assertThat(found.isFixed()).isTrue();
    }

    /**
     * 넓혀 찾았는지, 바꿀 수 없는 일정을 가리켰는지, 찾을 때 시각이 한 행으로 오간다. 가져온 일정의 제목은 봉인된
     * 칸에 산다.
     */
    @Test
    void roundTripsTheWidenedSearchTheBlockedScheduleAndTheSnapshots() {
        UUID weak = insertSchedule("발표 준비");
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ONE, "발표 준비", START_AT, START_AT.plusDays(1), null, null);
        TargetSearch search = new TargetSearch(
                reference,
                InterpretationOrigin.direct(),
                TargetNotFoundReason.NO_CLOSE_MATCH,
                List.of(weak),
                true,
                BlockedMatch.imported("강남 헤어살롱", "네이버 예약"),
                Map.of(
                        weak,
                        new TargetSnapshot(
                                START_AT.plusDays(2), START_AT.plusDays(2).plusHours(1), false)));

        ScheduleProposal saved = proposals.save(mutation(List.of(), List.of()).withTargetSearch(search));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().targetSearch())
                .isEqualTo(search);
        byte[] sealed = (byte[]) entityManager
                .createNativeQuery("SELECT target_blocked_match_enc FROM interpretations WHERE id = :id")
                .setParameter("id", saved.id())
                .getSingleResult();
        assertThat(new String(sealed, java.nio.charset.StandardCharsets.UTF_8))
                .as("가져온 일정의 제목은 평문으로 남지 않는다")
                .doesNotContain("헤어살롱");
    }

    /**
     * 반복 대상에서 찾을 때 고정한 회차(원래 날짜와 그 회차의 시각)가 저장된 시각과 함께 오간다. 선택 칸이라 마이그레이션이
     * 없다 — 이 칸이 없는 옛 행은 고정하지 않은 대상으로 읽힌다.
     */
    @Test
    void roundTripsThePinnedOccurrence() {
        UUID target = insertSchedule("주간 회의");
        TargetSearch search = new TargetSearch(
                null,
                null,
                null,
                List.of(),
                false,
                null,
                Map.of(
                        target,
                        new TargetSnapshot(
                                START_AT,
                                START_AT.plusHours(1),
                                false,
                                java.time.LocalDate.of(2026, 9, 29),
                                START_AT.plusWeeks(4),
                                START_AT.plusWeeks(4).plusHours(1),
                                false)));

        ScheduleProposal saved =
                proposals.save(mutation(List.of(target), List.of()).withTargetSearch(search));

        TargetSnapshot read = proposals
                .findByIdAndUserId(saved.id(), userId)
                .orElseThrow()
                .targetSearch()
                .snapshots()
                .get(target);
        assertThat(read).isEqualTo(search.snapshots().get(target));
        assertThat(read.occurrence()).isPresent();
    }

    /**
     * 3단계의 변경 칸 — 분 이동·새 제목·맞춘 종류·못 맞춘 종류 이름 — 과 "최근 일정" 표시·회차 범위가 한 행으로 오간다.
     * 새 제목과 못 맞춘 이름은 사용자가 쓴 글이라 봉인된 칸에 산다.
     */
    @Test
    void roundTripsTheStageThreeChangeFields() {
        UUID target = insertSchedule("치과");
        UUID category = insertCategory("운동");
        ScheduleDraft draft = new ScheduleDraft(
                "치과", null, null, null, null, null, null, null, null, category, null, null, null, null, null, -15,
                "스케일링", "수영");
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, true, OccurrenceScope.THIS);
        TargetSearch search = new TargetSearch(
                reference,
                InterpretationOrigin.direct(),
                null,
                List.of(),
                false,
                null,
                Map.of(),
                0,
                TargetPickedBy.RECENT_AI);
        ScheduleProposal proposal = ScheduleProposal.pending(
                        userId,
                        null,
                        ProposalType.UPDATE,
                        List.of(target),
                        List.of(),
                        ProposalReviewReason.AUTOMATION_MODE,
                        0.9,
                        false,
                        "방금 만든 거 스케일링으로 바꾸고 15분 당겨줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .withTargetSearch(search);

        ScheduleProposal saved = proposals.save(proposal);

        ScheduleProposal found = proposals.findByIdAndUserId(saved.id(), userId).orElseThrow();
        assertThat(found.proposedSchedule()).isEqualTo(draft);
        assertThat(found.targetSearch()).isEqualTo(search);
        byte[] sealed = (byte[]) entityManager
                .createNativeQuery("SELECT proposed_new_title_enc FROM interpretations WHERE id = :id")
                .setParameter("id", saved.id())
                .getSingleResult();
        assertThat(new String(sealed, java.nio.charset.StandardCharsets.UTF_8))
                .as("새 제목은 평문으로 남지 않는다")
                .doesNotContain("스케일링");
    }

    /** 변경이 대상에서 애매한 까닭(CHANGE_UNCLEAR의 changeUnclearReason)이 찾은 사정과 함께 오간다. */
    @Test
    void roundTripsWhyAChangeWasUnclear() {
        UUID target = insertSchedule("주간 회의");
        TargetSearch search = new TargetSearch(
                        new ScheduleReference(ReferenceScope.ONE, "회의", null, null, null, null, null, null),
                        InterpretationOrigin.direct(),
                        null,
                        List.of())
                .withChangeUnclear(ChangeUnclearReason.SERIES_DATE_FIXED);
        ScheduleProposal saved = proposals.save(ScheduleProposal.pending(
                        userId,
                        null,
                        ProposalType.UPDATE,
                        List.of(target),
                        List.of(),
                        ProposalReviewReason.CHANGE_UNCLEAR,
                        0.9,
                        false,
                        "회의 10월 5일로",
                        List.of(),
                        new ScheduleDraft(
                                "회의",
                                null,
                                java.time.LocalDate.of(2026, 10, 5),
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null),
                        InterpretationTrace.unknown())
                .withTargetSearch(search));

        ScheduleProposal found = proposals.findByIdAndUserId(saved.id(), userId).orElseThrow();
        assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.CHANGE_UNCLEAR);
        assertThat(found.targetSearch().changeUnclearReason()).isEqualTo(ChangeUnclearReason.SERIES_DATE_FIXED);
    }

    /** 참여 답 카드 — 읽은 답과 가리킨 요청(정한 것·고를 후보)이 오간다. 확신하지 못한 답은 비어 있다. */
    @Test
    void roundTripsTheInviteAnswer() {
        UUID run = insertSchedule("한강 10km");
        UUID party = insertSchedule("송년회");
        ScheduleDraft shown = new ScheduleDraft(
                "한강 10km", START_AT, null, null, null, null, false, null, null, null, null, null, null, null, null);
        ScheduleProposal answered = proposals.save(ScheduleProposal.answeringInvite(
                userId,
                null,
                List.of(run),
                List.of(),
                "DECLINE",
                ProposalReviewReason.AUTOMATION_MODE,
                0.96,
                "토요일은 못 가요",
                shown,
                InterpretationTrace.unknown()));
        ScheduleProposal picking = proposals.save(ScheduleProposal.answeringInvite(
                userId,
                null,
                List.of(),
                List.of(run, party),
                null,
                ProposalReviewReason.TARGET_AMBIGUOUS,
                0.9,
                "참석할게요",
                new ScheduleDraft(
                        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown()));

        ScheduleProposal foundAnswered =
                proposals.findByIdAndUserId(answered.id(), userId).orElseThrow();
        ScheduleProposal foundPicking =
                proposals.findByIdAndUserId(picking.id(), userId).orElseThrow();
        assertThat(foundAnswered.type()).isEqualTo(ProposalType.ANSWER_INVITE);
        assertThat(foundAnswered.inviteAnswer()).isEqualTo("DECLINE");
        assertThat(foundAnswered.targetScheduleIds()).containsExactly(run);
        assertThat(foundAnswered.proposedSchedule().title()).isEqualTo("한강 10km");
        assertThat(foundPicking.inviteAnswer()).isNull();
        assertThat(foundPicking.targetCandidateIds()).containsExactlyInAnyOrder(run, party);
    }

    /** 이 칸들이 생기기 전의 행은 전부 비어 있는 것으로 읽힌다. */
    @Test
    void readsARowWrittenBeforeTheStageThreeFieldsAsEmpty() {
        ScheduleProposal saved = proposals.save(mutation(List.of(), List.of()));

        ScheduleProposal found = proposals.findByIdAndUserId(saved.id(), userId).orElseThrow();
        assertThat(found.proposedSchedule().timeShiftMinutes()).isNull();
        assertThat(found.proposedSchedule().newTitle()).isNull();
        assertThat(found.proposedSchedule().unmatchedCategory()).isNull();
        assertThat(found.targetSearch().pickedBy()).isNull();
    }

    /** 다시 찾은 결과는 링크를 통째로 갈아 끼운다. 어제의 비슷한 일정이 오늘의 후보 옆에 남으면 안 된다. */
    @Test
    void replacesTheLinksWhenTheTargetIsSearchedAgain() {
        UUID weak = insertSchedule("필라테스");
        UUID first = insertSchedule("PT 1회차");
        UUID second = insertSchedule("PT 2회차");
        ScheduleReference reference = new ScheduleReference(ReferenceScope.ONE, "PT", null, null, null, null);
        ScheduleProposal saved = proposals.save(mutation(List.of(), List.of())
                .withTargetSearch(
                        new TargetSearch(reference, null, TargetNotFoundReason.NO_CLOSE_MATCH, List.of(weak))));

        proposals.saveRetargeted(saved.retargeted(
                List.of(),
                List.of(first, second),
                ProposalReviewReason.TARGET_AMBIGUOUS,
                false,
                new TargetSearch(reference, null, null, List.of())));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.targetCandidateIds()).containsExactly(first, second);
                    assertThat(found.targetSearch().weakCandidateIds()).isEmpty();
                    assertThat(found.targetSearch().notFoundReason()).isNull();
                    assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_AMBIGUOUS);
                });
    }

    private ScheduleProposal targeting(List<UUID> targetScheduleIds) {
        return mutation(targetScheduleIds, List.of());
    }

    private ScheduleProposal cancelling(List<UUID> targetScheduleIds) {
        return mutation(ProposalType.CANCEL, targetScheduleIds, List.of());
    }

    private ScheduleProposal offering(List<UUID> candidateIds) {
        return mutation(List.of(), candidateIds);
    }

    private ScheduleProposal mutation(List<UUID> targetScheduleIds, List<UUID> candidateIds) {
        return mutation(ProposalType.UPDATE, targetScheduleIds, candidateIds);
    }

    private ScheduleProposal mutation(ProposalType type, List<UUID> targetScheduleIds, List<UUID> candidateIds) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                null,
                type,
                targetScheduleIds,
                candidateIds,
                targetScheduleIds.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : null,
                0.9,
                false,
                "회의 전부 4시로 미뤄졌어요",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private void deleteSchedule(UUID id) {
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM schedules WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate());
    }

    private UUID insertSchedule(String title) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (
                            id, user_id, title_enc, start_at, end_at, all_day, timezone, status, source)
                        VALUES (:id, :userId, '\\x01'::bytea, :startAt, :endAt, FALSE, 'Asia/Seoul', 'ACTIVE', 'AI')""")
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("startAt", START_AT)
                .setParameter("endAt", START_AT.plusHours(1))
                .executeUpdate());
        return id;
    }

    private UUID insertCategory(String name) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order)
                        VALUES (:id, :userId, :name, '#6366F2', 0)""")
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("name", name)
                .executeUpdate());
        return id;
    }

    private ScheduleProposal fromImages(List<UUID> assetIds) {
        ScheduleDraft draft = new ScheduleDraft(
                "국어", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                null,
                assetIds,
                draft,
                InterpretationTrace.unknown());
    }

    private UUID insertAsset() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO assets (id, user_id, type, object_key, mime_type, size_bytes, status)
                        VALUES (:id, :userId, 'IMAGE', :objectKey, 'image/jpeg', 1024, 'UPLOADED')""")
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("objectKey", userId + "/" + id + ".jpg")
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
