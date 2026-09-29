package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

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
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchText;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 일정의 의미 벡터가 <b>잠긴 채로</b> 들어가고 그대로 돌아오는지, 제목이 바뀌면 옛 벡터가 사라지는지를 실제 Postgres에서
 * 본다. 증명할 것이 바이트와 한 문장짜리 조건부 저장이라 목으로는 안 된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleMatchVectorsTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-09-24T09:00:00Z");
    private static final String MODEL = "multilingual-e5-small";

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
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private final List<UUID> changed = new ArrayList<>();
    private ScheduleRepository schedules;
    private ScheduleMatchVectors vectors;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                Runnable::run,
                (user, scheduleId) -> changed.add(scheduleId));
        vectors = new JdbcScheduleMatchVectors(new NamedParameterJdbcTemplate(jdbc), cipher);
        userId = insertUser();
    }

    @Test
    void readsBackTheSealedVectorOfTheCurrentModel() {
        UUID id = save("PT 수업", NOW.plusDays(90));
        ScheduleMatchText text = vectors.textsOf(userId, List.of(id)).getFirst();
        float[] vector = {0.25f, -0.5f, 1f};

        assertThat(vectors.store(id, text.version(), MODEL, vector)).isTrue();

        assertThat(vectors.findForTargets(userId, query(10), MODEL))
                .singleElement()
                .satisfies(row -> assertThat(row.vector()).containsExactly(vector));
        assertThat(vectors.findForTargets(userId, query(10), "other-model"))
                .as("다른 모델의 벡터는 좌표계가 달라 없는 것으로 읽는다")
                .singleElement()
                .satisfies(row -> assertThat(row.missing()).isTrue());
    }

    /** 잠근 칸에 벡터가 그대로 보이면 제목을 잠근 뜻이 반쯤 사라진다. */
    /** 함께하는 일정을 뜻으로 찾을 때 — 소유자와 상관없이 그 일정들의 벡터를, 없으면 빈 줄로. */
    @Test
    void readsTheVectorsOfGivenSchedulesWhoeverOwnsThem() {
        UUID stored = save("PT 수업", NOW);
        UUID empty = save("필라테스", NOW.plusDays(1));
        float[] vector = {0.25f, -0.5f, 1f};
        vectors.store(
                stored, vectors.textsOf(userId, List.of(stored)).getFirst().version(), MODEL, vector);

        assertThat(vectors.findForSchedules(List.of(stored, empty), MODEL))
                .extracting(ScheduleMatchVector::scheduleId, ScheduleMatchVector::missing)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(stored, false),
                        org.assertj.core.groups.Tuple.tuple(empty, true));
        assertThat(vectors.findForSchedules(List.of(), MODEL)).isEmpty();
    }

    @Test
    void theStoredVectorIsSealed() {
        UUID id = save("PT 수업", NOW);
        float[] vector = {0.25f, -0.5f, 1f};
        vectors.store(id, vectors.textsOf(userId, List.of(id)).getFirst().version(), MODEL, vector);

        byte[] sealed = jdbc.queryForObject(
                "SELECT embedding_enc FROM schedule_match_embeddings WHERE schedule_id = ?", byte[].class, id);

        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain(JdbcScheduleMatchVectors.encode(vector));
    }

    /** 뜨는 사이 제목이 바뀌었으면 옛 제목의 벡터를 남기지 않는다. */
    @Test
    void refusesToStoreAVectorOfAnOlderVersion() {
        UUID id = save("PT 수업", NOW);
        long readVersion = vectors.textsOf(userId, List.of(id)).getFirst().version();
        schedules.update(id, userId, current -> current.applying(titled("필라테스")));

        assertThat(vectors.store(id, readVersion, MODEL, new float[] {1f})).isFalse();
        assertThat(vectors.findForTargets(userId, query(10), MODEL).getFirst().missing())
                .isTrue();
    }

    @Test
    void forgetsTheVectorAndAnnouncesItWhenTheTitleChanges() {
        UUID id = save("PT 수업", NOW);
        storeCurrent(id);
        changed.clear();

        schedules.update(id, userId, current -> current.applying(titled("필라테스")));

        assertThat(vectors.findForTargets(userId, query(10), MODEL).getFirst().missing())
                .isTrue();
        assertThat(changed).containsExactly(id);
    }

    /** 시각만 옮긴 저장은 글이 그대로라 벡터를 버리지 않는다. */
    @Test
    void keepsTheVectorWhenOnlyTheTimeMoves() {
        UUID id = save("PT 수업", NOW);
        storeCurrent(id);
        changed.clear();

        schedules.update(id, userId, current -> current.applying(moved(NOW.plusHours(2))));

        assertThat(vectors.findForTargets(userId, query(10), MODEL).getFirst().missing())
                .isFalse();
        assertThat(changed).isEmpty();
    }

    @Test
    void announcesANewSchedule() {
        UUID id = save("PT 수업", NOW);

        assertThat(changed).containsExactly(id);
    }

    /** 가리킨 날에 가까운 순이고, 남의 일정은 섞이지 않는다. */
    @Test
    void readsOnlyThisUsersSchedulesNearestFirst() {
        UUID far = save("먼 일정", NOW.plusDays(90));
        UUID near = save("가까운 일정", NOW.plusDays(1));
        UUID other = insertUser();
        schedules.save(Schedule.create(other, newSchedule("남의 일정", NOW)));

        assertThat(vectors.findForTargets(userId, query(10), MODEL))
                .extracting(ScheduleMatchVector::scheduleId)
                .containsExactly(near, far);
        assertThat(vectors.findForTargets(userId, query(1), MODEL))
                .extracting(ScheduleMatchVector::scheduleId)
                .containsExactly(near);
    }

    /** 채우기 작업은 빈 것만 id 순으로, 이어 읽을 자리부터 읽는다. 채운 것은 다시 걸리지 않는다. */
    @Test
    void listsOnlyTheMissingOnesInIdOrder() {
        UUID first = save("하나", NOW);
        UUID second = save("둘", NOW.plusDays(1));
        UUID filled = save("셋", NOW.plusDays(2));
        storeCurrent(filled);

        List<UUID> missing = vectors.findMissing(MODEL, null, 100).stream()
                .map(ScheduleMatchText::scheduleId)
                .filter(id -> id.equals(first) || id.equals(second) || id.equals(filled))
                .toList();

        assertThat(missing).containsExactlyInAnyOrder(first, second);
        UUID lower = first.compareTo(second) < 0 ? first : second;
        assertThat(vectors.findMissing(MODEL, lower, 100))
                .extracting(ScheduleMatchText::scheduleId)
                .doesNotContain(lower, filled);
    }

    /** 커밋 뒤·찾다가 뜨는 길도 채우기와 같은 거름을 건다. 가져온 일정과 지운 일정은 뜨지 않는다. */
    @Test
    void readsTextsOnlyOfSchedulesThatCanBeTargets() {
        UUID kept = save("PT 수업", NOW);
        UUID imported = save("가져온 일정", NOW);
        UUID cancelled = save("지운 일정", NOW);
        jdbc.update("UPDATE schedules SET source = 'IMPORTED' WHERE id = ?", imported);
        jdbc.update("UPDATE schedules SET status = 'CANCELLED' WHERE id = ?", cancelled);

        assertThat(vectors.textsOf(userId, List.of(kept, imported, cancelled)))
                .extracting(ScheduleMatchText::scheduleId)
                .containsExactly(kept);
    }

    private void storeCurrent(UUID id) {
        ScheduleMatchText text = vectors.textsOf(userId, List.of(id)).getFirst();
        assertThat(vectors.store(id, text.version(), MODEL, new float[] {1f, 0f}))
                .isTrue();
    }

    private UUID save(String title, OffsetDateTime startAt) {
        return schedules
                .save(Schedule.create(userId, newSchedule(title, startAt)))
                .id();
    }

    private static ScheduleTargetQuery query(int limit) {
        return new ScheduleTargetQuery(null, null, null, null, NOW, limit);
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(title, null, null, null, null, null, null, null, null);
    }

    private static ScheduleUpdate moved(OffsetDateTime startAt) {
        return new ScheduleUpdate(null, null, startAt, startAt.plusHours(1), null, null, null, null, null);
    }

    private static NewSchedule newSchedule(String title, OffsetDateTime startAt) {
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
                ScheduleRecurrence.NONE,
                null);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}
