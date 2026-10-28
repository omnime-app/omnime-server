package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneId;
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
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 일정이 들고 있는 <b>필드 하나하나가 조건으로 쓰일 때</b>의 경계. 범위와 커서는 각각
 * {@link ScheduleRangeQueryBoundaryTest}·{@link ScheduleCursorPagingBoundaryTest}에 있고, 여기는
 * 나머지 축이다 — 켜고 끄는 선택 조건, 문자열 부분일치, 상태, id 컬렉션, 알림 목록.
 *
 * <p>선택 조건을 끄는 일이 이 저장소에서 실제로 서버를 죽인 자리다. {@code :param IS NULL}로 끄면
 * Postgres가 그 파라미터의 타입을 정하지 못해 <b>준비 단계에서 통째로 실패한다.</b> 값이 null인지와
 * 무관하게 매번 나므로, 조합마다 실제로 한 번씩 돌려 보는 것 말고는 확인할 방법이 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleFieldFilterBoundaryTest {

    private int nextCategorySlot;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-09-07T00:00:00Z");
    private static final OffsetDateTime WEEK_LATER = OffsetDateTime.parse("2026-09-14T00:00:00Z");

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ScheduleRepository schedules;
    private UUID userId;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    /**
     * 범위는 한쪽만 올 수 있다. <b>끝만 주어진 경우</b>는 앵커 앞뒤 두 방향 쿼리가 모두 걸리는 조합이라,
     * 한쪽에만 조건이 붙어 있으면 그 방향의 후보만 통째로 새거나 사라진다.
     */
    @Test
    void findsCandidatesOnBothSidesOfTheAnchorWhenOnlyTheUpperBoundIsGiven() {
        Schedule past = save(timed("지난 회의", ANCHOR.minusDays(10)));
        Schedule soon = save(timed("곧 있을 회의", ANCHOR.plusHours(1)));
        save(timed("범위 밖 회의", WEEK_LATER.plusDays(1)));

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, WEEK_LATER, null, null, ANCHOR, 20))))
                .as("끝만 주어져도 앵커 앞뒤에서 함께 고르고 가까운 순으로 준다")
                .containsExactly(soon.id(), past.id());
    }

    /** 네 조건을 한꺼번에 켠 조합. 조건이 하나라도 잘못 붙으면 정답이 통째로 사라지므로 후보를 하나만 남겨 둔다. */
    @Test
    void appliesEveryOptionalConditionAtOnce() {
        Schedule wanted = save(allDayAt("강남 워크샵", ANCHOR.plusDays(1), "강남역 스타벅스"));
        save(allDayAt("판교 워크샵", ANCHOR.plusDays(1), "판교역"));
        save(timedAt("강남 회의", ANCHOR.plusDays(1), "강남역 스타벅스"));
        save(allDayAt("범위 밖 강남 워크샵", WEEK_LATER.plusDays(3), "강남역 스타벅스"));

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(ANCHOR, WEEK_LATER, "강남", true, ANCHOR, 20))))
                .as("네 조건이 AND로 묶인다")
                .containsExactly(wanted.id());
    }

    /**
     * {@code allDay}는 세 가지 상태를 가진 조건이다 — 말하지 않음({@code null}), 종일만, 종일 아닌 것만.
     * {@code false}를 "말하지 않음"으로 접으면 "회의 취소"의 후보에 그 날 종일 일정이 섞인다.
     */
    @Test
    void treatsAllDayFalseAsAFilterAndNotAsAnUnsetCondition() {
        Schedule meeting = save(timed("점심 회의", ANCHOR.plusHours(12)));
        Schedule vacation = save(allDayAt("휴가", ANCHOR.plusHours(0), null));

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, null, null, false, ANCHOR, 20))))
                .as("종일이 아닌 것만 달라는 조건이다")
                .containsExactly(meeting.id());
        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 20))))
                .as("말하지 않으면 둘 다 후보다")
                .containsExactlyInAnyOrder(meeting.id(), vacation.id());
    }

    /**
     * 장소 일치는 양쪽을 {@code LOWER()}로 낮춰 비교한다. 낮추는 쪽이 하나라도 빠지면 사용자가 대문자로
     * 말한 순간 후보가 0건이 된다. 한글은 대소문자가 없으므로 그대로 통과해야 한다.
     */
    @Test
    void matchesTheLocationIgnoringCaseAcrossAsciiAndKorean() {
        Schedule gangnam = save(timedAt("회의", ANCHOR.plusHours(1), "강남역 Starbucks 2F"));
        save(timedAt("다른 회의", ANCHOR.plusHours(2), "판교 카페"));

        assertThat(targetIdsOf(find(location("starbucks")))).containsExactly(gangnam.id());
        assertThat(targetIdsOf(find(location("STARBUCKS"))))
                .as("사용자가 대문자로 말해도 같은 후보다")
                .containsExactly(gangnam.id());
        assertThat(targetIdsOf(find(location("강남")))).containsExactly(gangnam.id());
    }

    /**
     * 장소 일치에 {@code LIKE}가 아니라 {@code LOCATE}를 쓰는 이유가 여기 있다. {@code %}와 {@code _}가
     * 와일드카드로 새면 "회의실 A_1"을 찾는 요청이 아무 장소나 다 걸어 온다.
     */
    @Test
    void treatsLikeMetacharactersInTheLocationAsLiterals() {
        Schedule underscore = save(timedAt("스터디", ANCHOR.plusHours(1), "회의실 A_1"));
        Schedule percent = save(timedAt("할인 행사", ANCHOR.plusHours(2), "3층 50% 매장"));
        save(timedAt("다른 회의", ANCHOR.plusHours(3), "회의실 AX1"));

        assertThat(targetIdsOf(find(location("A_1")))).containsExactly(underscore.id());
        assertThat(targetIdsOf(find(location("A%1"))))
                .as("%는 와일드카드가 아니라 찾을 문자다")
                .isEmpty();
        assertThat(targetIdsOf(find(location("50%")))).containsExactly(percent.id());
    }

    /** 사용자가 넣은 앞뒤 공백은 조용히 지우고, 공백뿐인 장소는 조건 없음과 같다. 보이지 않는 차이로 후보를 지우지 않는다. */
    @Test
    void stripsSurroundingWhitespaceFromTheLocationAndTreatsABlankOneAsNoCondition() {
        Schedule gangnam = save(timedAt("회의", ANCHOR.plusHours(1), "강남역 스타벅스"));
        Schedule pangyo = save(timedAt("다른 회의", ANCHOR.plusHours(2), "판교 카페"));

        assertThat(targetIdsOf(find(location("  강남  ")))).containsExactly(gangnam.id());
        assertThat(targetIdsOf(find(location("   "))))
                .as("공백뿐인 장소는 조건을 걸지 않은 것이다")
                .containsExactlyInAnyOrder(gangnam.id(), pangyo.id());
        assertThat(targetIdsOf(find(location("")))).containsExactlyInAnyOrder(gangnam.id(), pangyo.id());
    }

    /**
     * 장소가 비어 있는 일정은 장소를 물었을 때 빠져야 한다. SQL에서 {@code LOCATE(x, NULL)}은
     * {@code NULL}이고 {@code NULL > 0}은 참이 아니므로 자연히 빠지지만, 그 성질에 기대는 조건이라
     * 한 번 못 박아 둔다.
     */
    @Test
    void dropsSchedulesWithNoLocationWhenALocationIsAsked() {
        Schedule located = save(timedAt("회의", ANCHOR.plusHours(1), "강남역"));
        save(timed("장소 없는 회의", ANCHOR.plusHours(2)));

        assertThat(targetIdsOf(find(location("강남")))).containsExactly(located.id());
    }

    /**
     * 대상 후보는 {@code status = 'ACTIVE'}인 행만이다. 취소된 일정이 후보로 올라오면 "그 회의 미뤄줘"가
     * 이미 없는 일정을 가리키게 된다.
     */
    @Test
    void excludesSchedulesThatAreNotActiveFromTargetCandidates() {
        Schedule active = save(timed("살아 있는 회의", ANCHOR.plusHours(1)));
        Schedule cancelled = save(timed("취소된 회의", ANCHOR.plusHours(2)));
        markCancelled(cancelled.id());

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 20))))
                .as("ACTIVE가 아닌 행은 후보가 아니다")
                .containsExactly(active.id());
    }

    /**
     * 앵커 앞뒤에서 각각 상한만큼 읽는 이유는 <b>한쪽이 비었을 때 반대쪽이 채워야</b> 하기 때문이다.
     * 미래가 두 건뿐이면 나머지는 과거에서 온다.
     */
    @Test
    void fillsTheLimitFromThePastWhenTheFutureRunsOut() {
        Schedule tenMinutesLater = save(timed("10분 뒤", ANCHOR.plusMinutes(10)));
        Schedule twentyFiveMinutesLater = save(timed("25분 뒤", ANCHOR.plusMinutes(25)));
        Schedule twentyMinutesAgo = save(timed("20분 전", ANCHOR.minusMinutes(20)));
        Schedule fortyMinutesAgo = save(timed("40분 전", ANCHOR.minusMinutes(40)));
        save(timed("60분 전", ANCHOR.minusMinutes(60)));
        save(timed("80분 전", ANCHOR.minusMinutes(80)));

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 4))))
                .as("가까운 순으로 네 건, 방향은 가리지 않는다")
                .containsExactly(
                        tenMinutesLater.id(), twentyMinutesAgo.id(), twentyFiveMinutesLater.id(), fortyMinutesAgo.id());
    }

    /**
     * 반복 계열의 거리는 0으로 친다. 계열의 {@code startAt}은 첫 회차라 오래된 계열일수록 앵커에서
     * 멀어지는데, 살아 있는 계열이라면 앵커 날짜에도 회차가 있다. 거리로 줄 세우면 정작 맞는 후보가
     * 상한에 밀려 잘린다.
     */
    @Test
    void keepsARecurringSeriesAheadOfNearerSingleEventsWhenTheLimitCuts() {
        Schedule series = save(series("주간 스터디", ANCHOR.minusYears(2)));
        save(timed("1시간 뒤 회의", ANCHOR.plusHours(1)));
        save(timed("2시간 뒤 회의", ANCHOR.plusHours(2)));

        assertThat(targetIdsOf(find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 1))))
                .as("2년 전에 시작한 계열이라도 이번 주에 회차가 있다")
                .containsExactly(series.id());
    }

    /** 빈 컬렉션으로 묻는 일은 실제로 일어난다. {@code IN ()}은 Postgres에서 문법 오류이므로 쿼리까지 가면 안 된다. */
    @Test
    void answersEmptyForEmptyIdCollections() {
        save(timed("회의", ANCHOR.plusHours(1)));

        assertThat(schedules.findAllByIdInAndUserId(List.of(), userId)).isEmpty();
        assertThat(schedules.findIdsByInterpretationIds(userId, List.of())).isEmpty();
        assertThat(schedules.findAllByIdInAndUserId(List.of(UUID.randomUUID()), userId))
                .as("없는 id를 물어도 빈 목록이지 예외가 아니다")
                .isEmpty();
    }

    /**
     * <b>남의 일정 id가 섞여 들어오는 것은 공격이지 실수가 아니다.</b> 제안이 내민 후보를 그리려고
     * id 묶음을 그대로 넘기는 자리라, 소유자 조건이 빠지면 남의 일정 제목이 그대로 화면에 뜬다.
     */
    @Test
    void neverLeaksAnotherUsersScheduleThroughAnIdCollection() {
        UUID otherUserId = insertUser();
        Schedule mine = save(timed("내 회의", ANCHOR.plusHours(1)));
        Schedule theirs = schedules.save(Schedule.create(otherUserId, timed("남의 회의", ANCHOR.plusHours(1))));

        assertThat(schedules.findAllByIdInAndUserId(List.of(mine.id(), theirs.id()), userId).stream()
                        .map(Schedule::id))
                .as("섞여 들어와도 내 것만 나온다")
                .containsExactly(mine.id());
        assertThat(schedules.findAllByIdInAndUserId(List.of(theirs.id()), userId))
                .isEmpty();
    }

    /**
     * 해석 id에서 일정 id로 건너뛰는 지도다. 아직 수락하지 않은 제안, 애초에 없는 해석 id, 남의 해석이
     * 섞여도 결과에 자리를 차지하면 안 된다 — 인박스가 "이미 만들었음"을 잘못 그린다.
     */
    @Test
    void mapsOnlyTheInterpretationsThatActuallyProducedAScheduleForThisUser() {
        UUID otherUserId = insertUser();
        UUID acceptedId = insertInterpretation(userId);
        UUID untouchedId = insertInterpretation(userId);
        UUID theirInterpretationId = insertInterpretation(otherUserId);

        Schedule mine = schedules.save(Schedule.createFromInterpretation(
                userId, timed("수락한 제안", ANCHOR.plusHours(1)), acceptedId, ScheduleOrigin.none()));
        schedules.save(Schedule.createFromInterpretation(
                otherUserId, timed("남이 수락한 제안", ANCHOR.plusHours(1)), theirInterpretationId, ScheduleOrigin.none()));
        save(timed("손으로 만든 일정", ANCHOR.plusHours(2)));

        Map<UUID, UUID> found = schedules.findIdsByInterpretationIds(
                userId, List.of(acceptedId, untouchedId, theirInterpretationId, UUID.randomUUID()));

        assertThat(found).as("수락된 내 제안 하나뿐이다").containsExactly(Map.entry(acceptedId, mine.id()));
    }

    /**
     * 모든 컬럼이 한 번은 왕복해야 한다. 매핑이 빠진 컬럼은 저장할 때도 읽을 때도 조용히 {@code null}이
     * 되므로 조회 조건이 멀쩡해도 화면에서 값만 사라진다.
     */
    @Test
    void roundTripsEveryFieldThroughSaveAndFind() {
        UUID categoryId = insertCategory("업무");
        UUID interpretationId = insertInterpretation(userId);
        ScheduleOrigin origin = new ScheduleOrigin("KAKAO", "room-7", "팀 대화방", "msg-42");
        NewSchedule input = new NewSchedule(
                "분기 회고",
                "지난 분기 KPT",
                ANCHOR.plusDays(1),
                ANCHOR.plusDays(1).plusHours(2),
                false,
                "Asia/Seoul",
                "회의실 A",
                "#6366F2",
                categoryId,
                List.of(60, 10),
                ScheduleRecurrence.MONTHLY,
                ANCHOR.plusYears(1));

        Schedule saved = schedules.save(Schedule.createFromInterpretation(userId, input, interpretationId, origin));
        Schedule found = schedules.findByIdAndUserId(saved.id(), userId).orElseThrow();

        assertThat(found.title()).isEqualTo("분기 회고");
        assertThat(found.description()).isEqualTo("지난 분기 KPT");
        assertThat(found.startAt()).isEqualTo(input.startAt());
        assertThat(found.endAt()).isEqualTo(input.endAt());
        assertThat(found.allDay()).isFalse();
        assertThat(found.timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(found.location()).isEqualTo("회의실 A");
        assertThat(found.color()).isEqualTo("#6366F2");
        assertThat(found.categoryId()).isEqualTo(categoryId);
        assertThat(found.source()).isEqualTo(ScheduleSource.AI);
        assertThat(found.interpretationId()).isEqualTo(interpretationId);
        assertThat(found.origin()).isEqualTo(origin);
        assertThat(found.status()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(found.recurrence()).isEqualTo(ScheduleRecurrence.MONTHLY);
        assertThat(found.recurrenceEndAt()).isEqualTo(input.recurrenceEndAt());
        assertThat(found.reminderMinutesBeforeList()).containsExactlyInAnyOrder(60, 10);
    }

    /** 손으로 만든 일정은 출처가 비어 있어야 한다. 비어 있음이 곧 "가리킬 원본이 없다"는 뜻이다. */
    @Test
    void leavesTheOriginEmptyForAManuallyCreatedSchedule() {
        Schedule saved = save(timed("손으로 만든 일정", ANCHOR.plusHours(1)));
        Schedule found = schedules.findByIdAndUserId(saved.id(), userId).orElseThrow();

        assertThat(found.origin()).isEqualTo(ScheduleOrigin.none());
        assertThat(found.origin().isPresent()).isFalse();
        assertThat(found.source()).isEqualTo(ScheduleSource.MANUAL);
        assertThat(found.interpretationId()).isNull();
        assertThat(found.categoryId()).as("무카테고리는 예외 상황이 아니라 정상 상태다").isNull();
    }

    /**
     * 알림은 별도 테이블이라 저장이 두 단계다. 통째로 교체하는 계약이므로 <b>빈 리스트는 전부 지우라는
     * 뜻</b>이고, 남아 있으면 사용자가 끈 알림이 계속 울린다.
     */
    @Test
    void replacesTheWholeReminderListOnSaveAndClearsItWithAnEmptyList() {
        Schedule saved = schedules.save(Schedule.create(userId, reminding(List.of(10, 30))));

        Schedule replaced = schedules.save(saved.applying(update(List.of(60))));
        assertThat(replaced.reminderMinutesBeforeList()).containsExactly(60);
        assertThat(schedules.findByIdAndUserId(saved.id(), userId).orElseThrow().reminderMinutesBeforeList())
                .as("30분 알림은 남지 않는다")
                .containsExactly(60);

        schedules.save(replaced.applying(update(List.of())));
        assertThat(schedules.findByIdAndUserId(saved.id(), userId).orElseThrow().reminderMinutesBeforeList())
                .as("빈 리스트는 전부 지우라는 뜻이다")
                .isEmpty();
    }

    /**
     * {@code (schedule_id, minutes_before)}가 유니크라 같은 값을 두 번 넣으면 저장 자체가 실패한다.
     * 도메인이 미리 접어 주므로 0분 알림("정각에 알림")은 그대로 살아남는다.
     */
    @Test
    void foldsDuplicateReminderOffsetsAndKeepsZero() {
        Schedule saved = schedules.save(Schedule.create(userId, reminding(List.of(0, 10, 10, 0))));

        assertThat(saved.reminderMinutesBeforeList()).containsExactly(0, 10);
        assertThat(schedules.findByIdAndUserId(saved.id(), userId).orElseThrow().reminderMinutesBeforeList())
                .as("0분은 유효한 값이고 중복만 접힌다")
                .containsExactlyInAnyOrder(0, 10);
    }

    /**
     * 음수 알림은 <b>시작 뒤</b>를 뜻한다. 하루 종일 일정은 자정에 시작하므로 "그날 아침 7시"가
     * -420이고, 컬럼이 {@code INT}라 그대로 저장된다.
     */
    @Test
    void keepsAnOffsetAfterTheStart() {
        Schedule saved = schedules.save(Schedule.create(userId, reminding(List.of(-420))));

        assertThat(schedules.findByIdAndUserId(saved.id(), userId).orElseThrow().reminderMinutesBeforeList())
                .containsExactly(-420);
    }

    /** 자정에서 하루를 넘어가면 이미 그날이 아니다. 데이터베이스에 닿기 전에 도메인이 막는다. */
    @Test
    void refusesAnOffsetMoreThanADayAfterTheStartBeforeItReachesTheDatabase() {
        assertThatThrownBy(() -> Schedule.create(userId, reminding(List.of(-1441))))
                .isInstanceOf(InvalidReminderOffsetException.class);
    }

    /** 일정을 지우면 보이지 않고, 알림 줄은 남는다 — 지움 표시라 되살리면 알림까지 돌아온다(알림은 앱이 일정 목록으로 건다). */
    @Test
    void hidesTheScheduleAndKeepsItsRemindersWhenDeleted() {
        Schedule saved = schedules.save(Schedule.create(userId, reminding(List.of(10, 30))));

        schedules.deleteById(saved.id(), ScheduleDeletion.by(userId, ScheduleDeletedVia.APP));

        assertThat(schedules.findByIdAndUserId(saved.id(), userId)).isEmpty();
        assertThat(reminderJpaRepository.findByScheduleId(saved.id())).hasSize(2);
    }

    @Test
    void returnsAnEmptyOptionalForAnotherUsersScheduleOrAnUnknownId() {
        UUID otherUserId = insertUser();
        Schedule theirs = schedules.save(Schedule.create(otherUserId, timed("남의 회의", ANCHOR.plusHours(1))));

        assertThat(schedules.findByIdAndUserId(theirs.id(), userId))
                .as("소유자까지 함께 확인한다")
                .isEmpty();
        assertThat(schedules.findByIdAndUserId(UUID.randomUUID(), userId)).isEmpty();
    }

    private List<ScheduleTargetView> find(ScheduleTargetQuery query) {
        return schedules.findTargetCandidates(userId, query);
    }

    private static ScheduleTargetQuery location(String location) {
        return new ScheduleTargetQuery(null, null, location, null, ANCHOR, 20);
    }

    private static ScheduleUpdate update(List<Integer> reminderMinutesBeforeList) {
        return new ScheduleUpdate(null, null, null, null, null, null, null, null, reminderMinutesBeforeList);
    }

    private static List<UUID> targetIdsOf(List<ScheduleTargetView> found) {
        return found.stream().map(ScheduleTargetView::id).toList();
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }

    /** 취소 상태를 만드는 경로가 프로덕션에 없으므로 행을 직접 바꾼다. 조회가 그 행을 어떻게 다루는지가 관심사다. */
    private void markCancelled(UUID scheduleId) {
        entityManager
                .createNativeQuery("UPDATE schedules SET status = 'CANCELLED' WHERE id = :id")
                .setParameter("id", scheduleId)
                .executeUpdate();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    /** {@code sort_order}는 사용자당 유일한 자리 번호다. 부를 때마다 다음 자리를 집는다. */
    private UUID insertCategory(String name) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order)
                        VALUES (:id, :userId, :name, :color, :slot)
                        """)
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("name", name)
                .setParameter("color", "#6366F2")
                .setParameter("slot", nextCategorySlot++)
                .executeUpdate();
        return id;
    }

    private UUID insertInterpretation(UUID ownerId) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretations (id, user_id, status, confidence)
                        VALUES (:id, :userId, 'COMPLETED', 0.9)
                        """)
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .executeUpdate();
        return id;
    }

    private static NewSchedule timed(String title, OffsetDateTime startAt) {
        return timedAt(title, startAt, null);
    }

    private static NewSchedule timedAt(String title, OffsetDateTime startAt, String location) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                location,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule allDayAt(String title, OffsetDateTime startAt, String location) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusDays(1),
                true,
                "UTC",
                location,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule series(String title, OffsetDateTime startAt) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
    }

    private static NewSchedule reminding(List<Integer> reminderMinutesBeforeList) {
        return new NewSchedule(
                "알림 있는 회의",
                null,
                ANCHOR.plusDays(1),
                ANCHOR.plusDays(1).plusHours(1),
                false,
                "UTC",
                null,
                null,
                null,
                reminderMinutesBeforeList,
                ScheduleRecurrence.NONE,
                null);
    }
}
