package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleMeaningVector;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchText;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 일정의 의미 벡터를 뜨는 세 길 — 커밋 뒤, 찾다가 빈 것을 만났을 때, 채우기 작업 — 이 같은 규칙(제목 + 설명,
 * 찾히는 쪽 접두어)으로 뜨고, 어느 길도 저장이나 찾기를 실패시키지 않는지 본다.
 */
class ScheduleMatchIndexerTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-09-24T09:00:00Z");

    private final StoredVectors stored = new StoredVectors();
    private final RecordingEmbeddings embeddings = new RecordingEmbeddings();

    @Test
    void embedsTitleAndDescriptionAsPassagesAndStoresThem() {
        UUID id = stored.text("PT 수업", "하체 위주");

        new ScheduleMatchIndexer(stored, embeddings, Runnable::run).changed(USER_ID, id);

        assertThat(embeddings.texts).containsExactly("PT 수업 하체 위주");
        assertThat(embeddings.roles).containsOnly(EmbeddingRole.PASSAGE);
        assertThat(stored.vectors).containsKey(id);
    }

    /** 커밋 뒤 뜨기가 실패해도 저장은 이미 끝났다. 던지지 않는다 — 채우기 작업이 줍는다. */
    @Test
    void swallowsAFailureAfterSave() {
        UUID id = stored.text("PT 수업", null);
        embeddings.broken = true;

        new ScheduleMatchIndexer(stored, embeddings, Runnable::run).changed(USER_ID, id);

        assertThat(stored.vectors).isEmpty();
    }

    @Test
    void dropsTheWorkWhenTheQueueRejectsIt() {
        UUID id = stored.text("PT 수업", null);

        new ScheduleMatchIndexer(stored, embeddings, command -> {
                    throw new java.util.concurrent.RejectedExecutionException("full");
                })
                .changed(USER_ID, id);

        assertThat(stored.vectors).isEmpty();
    }

    /** 채우기는 빈 것을 덩어리로 이어 읽는다. 다시 돌려도 채운 것은 다시 뜨지 않는다. */
    @Test
    void fillsEveryMissingVectorInBatchesAndIsIdempotent() {
        for (int i = 0; i < 5; i++) {
            stored.text("일정 " + i, null);
        }
        ScheduleMatchIndexer indexer = new ScheduleMatchIndexer(stored, embeddings, Runnable::run);

        assertThat(indexer.fillMissing(2, 10)).isEqualTo(5);
        assertThat(stored.vectors).hasSize(5);
        assertThat(indexer.fillMissing(2, 10)).isZero();
    }

    @Test
    void stopsAfterTheBatchLimit() {
        for (int i = 0; i < 5; i++) {
            stored.text("일정 " + i, null);
        }

        assertThat(new ScheduleMatchIndexer(stored, embeddings, Runnable::run).fillMissing(2, 1))
                .isEqualTo(2);
    }

    /** 끝내 뜨지 못하는 행 하나가 덩어리째 실패시켜도 나머지는 채워지고, 다음 실행도 그 행에 막히지 않는다. */
    @Test
    void aRowThatNeverEmbedsDoesNotBlockTheRest() {
        stored.text("일정 0", null);
        UUID poisoned = stored.text("망가진 일정", null);
        for (int i = 1; i < 5; i++) {
            stored.text("일정 " + i, null);
        }
        embeddings.poison = "망가진 일정";
        ScheduleMatchIndexer indexer = new ScheduleMatchIndexer(stored, embeddings, Runnable::run);

        assertThat(indexer.fillMissing(2, 10)).isEqualTo(5);
        assertThat(stored.vectors).hasSize(5).doesNotContainKey(poisoned);
        for (int run = 0; run < 3; run++) {
            assertThat(indexer.fillMissing(2, 10)).isZero();
        }

        stored.text("새 일정", null);
        assertThat(indexer.fillMissing(2, 10)).as("못 뜨는 행 뒤에 새로 생긴 것도 채운다").isEqualTo(1);
    }

    /** 임베딩이 통째로 안 되면 몇 건만 시도하고 멈춘다. 다음 실행은 멈춘 뒤부터 읽고, 끝에 닿으면 처음으로 돈다. */
    @Test
    void givesUpARunWhenNothingEmbedsAndResumesPastItNextTime() {
        for (int i = 0; i < 6; i++) {
            stored.text("일정 " + i, null);
        }
        ScheduleMatchIndexer indexer = new ScheduleMatchIndexer(stored, embeddings, Runnable::run);
        embeddings.broken = true;

        assertThat(indexer.fillMissing(10, 10)).isZero();
        assertThat(embeddings.calls)
                .as("덩어리 한 번 + 한 건씩 " + ScheduleMatchIndexer.GIVE_UP_AFTER + "번")
                .isEqualTo(1 + ScheduleMatchIndexer.GIVE_UP_AFTER);

        embeddings.broken = false;
        assertThat(indexer.fillMissing(10, 10)).as("멈춘 뒤부터 끝까지").isEqualTo(3);
        assertThat(indexer.fillMissing(10, 10)).as("처음으로 돌아가 건너뛴 것을 줍는다").isEqualTo(3);
        assertThat(stored.vectors).hasSize(6);
    }

    /** 찾다가 빈 벡터를 만나면 상한까지 그 자리에서 뜬다. 넘는 것은 이번에는 빠진다. */
    @Test
    void theFinderFillsMissingVectorsUpToTheLimit() {
        InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
        UUID first = schedules.save(schedule("PT")).id();
        UUID second = schedules.save(schedule("필라테스")).id();
        UUID third = schedules.save(schedule("요가")).id();
        stored.given(first, "PT");
        stored.given(second, "필라테스");
        stored.given(third, "요가");
        stored.vectors.put(first, new float[] {1f, 0f});

        List<ScheduleMeaningVector> vectors =
                finder(schedules, 1).findMeaningVectors(USER_ID, undated("PT"), false, 100);

        assertThat(vectors).extracting(ScheduleMeaningVector::scheduleId).containsExactly(first, second);
        assertThat(embeddings.texts).containsExactly("필라테스");
    }

    /** 의미로 고른 일정을 읽을 때 장소처럼 잠긴 칸의 조건을 건다. 고른 순서를 지킨다. */
    @Test
    void theFinderReadsChosenSchedulesInOrderAndAppliesTheLocation() {
        InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
        UUID gangnam = schedules.save(schedule("PT", "강남점")).id();
        UUID hongdae = schedules.save(schedule("PT", "홍대점")).id();
        UUID also = schedules.save(schedule("PT 상담", "강남점 3층")).id();

        List<ScheduleTargetCandidate> found = finder(schedules, 0)
                .findCandidatesByIds(
                        USER_ID,
                        new ScheduleReference(ReferenceScope.ONE, "PT", null, null, "강남", null),
                        List.of(also, hongdae, gangnam));

        assertThat(found).extracting(ScheduleTargetCandidate::scheduleId).containsExactly(also, gangnam);
    }

    /**
     * 할 일만 찾는 의미 조회가 내가 만든 모임 할 일도 든다 — 모임 일정은 종류가 없어 종류 id로 거르는 조회에 걸리지 않는다. 할 일 종류가
     * 하나도 없는 사람이어도 그렇다. 모임 할 일이 아닌 일정은 들지 않는다.
     */
    @Test
    void theTodoOnlyMeaningLookupIncludesMyTeamTodos() {
        InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
        UUID teamTodo = schedules.save(schedule("보고서")).id();
        UUID other = schedules.save(schedule("회의")).id();
        stored.given(teamTodo, "보고서");
        stored.given(other, "회의");
        stored.vectors.put(teamTodo, new float[] {1f, 0f});
        stored.vectors.put(other, new float[] {0f, 1f});
        ReferenceScheduleTargetFinder finder = new ReferenceScheduleTargetFinder(
                schedules,
                new InMemoryScheduleCategoryRepository(),
                new InMemoryScheduleCompletions(),
                userId -> ZoneId.of("Asia/Seoul"),
                Clock.fixed(Instant.from(NOW), ZoneOffset.UTC),
                stored,
                new ScheduleMatchIndexer(stored, embeddings, Runnable::run),
                embeddings,
                0,
                null,
                new ResolveScheduleAccess(new InMemoryScheduleMembers(schedules)),
                SharedTargetSchedules.NONE,
                ids -> Map.of(),
                userId -> userId.equals(USER_ID) ? java.util.Set.of(teamTodo) : java.util.Set.of());

        assertThat(finder.findMeaningVectors(USER_ID, undated("보고서"), true, 100))
                .extracting(ScheduleMeaningVector::scheduleId)
                .containsExactly(teamTodo);
        assertThat(finder.findMeaningVectors(USER_ID, undated("보고서"), false, 100))
                .extracting(ScheduleMeaningVector::scheduleId)
                .containsExactly(teamTodo, other);
        assertThat(finder.findMeaningVectors(UUID.randomUUID(), undated("보고서"), true, 100))
                .isEmpty();
    }

    private ReferenceScheduleTargetFinder finder(InMemoryScheduleRepository schedules, int lazyFillLimit) {
        return new ReferenceScheduleTargetFinder(
                schedules,
                new InMemoryScheduleCategoryRepository(),
                new InMemoryScheduleCompletions(),
                userId -> ZoneId.of("Asia/Seoul"),
                Clock.fixed(Instant.from(NOW), ZoneOffset.UTC),
                stored,
                new ScheduleMatchIndexer(stored, embeddings, Runnable::run),
                embeddings,
                lazyFillLimit,
                null,
                new ResolveScheduleAccess(new InMemoryScheduleMembers(schedules)),
                SharedTargetSchedules.NONE);
    }

    private static ScheduleReference undated(String query) {
        return new ScheduleReference(ReferenceScope.ONE, query, null, null, null, null);
    }

    private static Schedule schedule(String title) {
        return schedule(title, null);
    }

    private static Schedule schedule(String title, String location) {
        return Schedule.create(
                USER_ID,
                new NewSchedule(
                        title,
                        null,
                        NOW,
                        NOW.plusHours(1),
                        false,
                        "Asia/Seoul",
                        location,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null));
    }

    /** 저장소 대역. 글과 벡터를 따로 들고, 넣은 순서가 곧 "가까운 순"이다. */
    private static final class StoredVectors implements ScheduleMatchVectors {

        private final Map<UUID, ScheduleMatchText> texts = new LinkedHashMap<>();
        private final Map<UUID, float[]> vectors = new LinkedHashMap<>();

        private UUID text(String title, String description) {
            UUID id = UUID.randomUUID();
            texts.put(id, new ScheduleMatchText(id, 0, title, description));
            return id;
        }

        private void given(UUID id, String title) {
            texts.put(id, new ScheduleMatchText(id, 0, title, null));
        }

        @Override
        public List<ScheduleMatchVector> findForTargets(UUID userId, ScheduleTargetQuery query, String model) {
            return texts.keySet().stream()
                    .limit(query.limit())
                    .map(id -> new ScheduleMatchVector(id, 0, vectors.get(id)))
                    .toList();
        }

        @Override
        public List<ScheduleMatchVector> findForSchedules(Collection<UUID> scheduleIds, String model) {
            return texts.keySet().stream()
                    .filter(scheduleIds::contains)
                    .map(id -> new ScheduleMatchVector(id, 0, vectors.get(id)))
                    .toList();
        }

        @Override
        public List<ScheduleMatchText> textsOf(UUID userId, Collection<UUID> scheduleIds) {
            return scheduleIds.stream().map(texts::get).filter(t -> t != null).toList();
        }

        @Override
        public List<ScheduleMatchText> findMissing(String model, UUID after, int limit) {
            List<ScheduleMatchText> missing = new ArrayList<>();
            boolean passed = after == null;
            for (ScheduleMatchText text : texts.values()) {
                if (!passed) {
                    passed = text.scheduleId().equals(after);
                    continue;
                }
                if (!vectors.containsKey(text.scheduleId()) && missing.size() < limit) {
                    missing.add(text);
                }
            }
            return missing;
        }

        @Override
        public boolean store(UUID scheduleId, long version, String model, float[] vector) {
            vectors.put(scheduleId, vector);
            return true;
        }
    }

    private static final class RecordingEmbeddings implements EmbeddingGateway {

        private final List<String> texts = new ArrayList<>();
        private final List<EmbeddingRole> roles = new ArrayList<>();
        private boolean broken;
        /** 이 글이 끼면 덩어리째 실패한다. 끝내 뜨지 못하는 행이다. */
        private String poison;

        private int calls;

        @Override
        public String model() {
            return "fixed";
        }

        @Override
        public List<List<Float>> embedAll(List<String> batch, EmbeddingRole role) {
            calls++;
            if (broken || (poison != null && batch.contains(poison))) {
                throw new IllegalStateException("임베딩이 죽었다");
            }
            texts.addAll(batch);
            roles.add(role);
            return batch.stream().map(text -> List.of(1f, 0f)).toList();
        }
    }
}
