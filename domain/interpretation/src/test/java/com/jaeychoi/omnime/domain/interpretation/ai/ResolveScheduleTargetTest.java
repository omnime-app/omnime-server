package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/**
 * 변경·취소가 어느 확정 일정을 가리키는지 정하는 판정.
 *
 * <p><b>비우는 쪽으로 기운다.</b> 선별 관문과 방향이 반대다 — 그쪽은 막으면 일정이 사라지므로 통과가
 * 안전하지만, 이쪽은 아무거나 고르면 남의 일정이 바뀌므로 비우는 것이 안전하다. 비면 제안이
 * {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고른다.
 */
class ResolveScheduleTargetTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-10T15:00:00+09:00");
    private static final Duration WINDOW = Duration.ofDays(7);

    /** 같은 뜻 = 같은 방향. 코사인을 손으로 정할 수 있게 2차원으로 둔다. */
    private static final List<Float> MEETING = List.of(1f, 0f);

    private static final List<Float> SIMILAR_MEETING = List.of(0.9f, 0.436f);
    private static final List<Float> LUNCH = List.of(0f, 1f);

    private final FixedEmbeddings embeddings = new FixedEmbeddings();

    @Test
    void picksTheScheduleWhoseTitleAndTimeLineUp() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        candidate(wanted, "주간 회의", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusDays(3), null))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(resolved.scheduleId()).isEqualTo(wanted);
        assertThat(resolved.candidates()).as("정해졌으면 고를 것이 없다").isEmpty();
    }

    /** 제목이 다르게 불린 경우를 위한 항이 임베딩이다. 그 몫만 주고 답을 정하게 두지는 않는다. */
    @Test
    void matchesAScheduleThatIsCalledSomethingElse() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        candidate(wanted, "주간 팀 미팅", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusDays(3), null))
                .resolve(USER_ID, ProposalType.UPDATE, draft("회의", START_AT), null, "slack");

        assertThat(resolved.scheduleId()).isEqualTo(wanted);
    }

    /**
     * "회의"가 같은 주에 둘이면 어느 것을 고르든 동전 던지기다. 1위가 2위를 충분히 떼지 못하면 비운다 —
     * 여기서 하나를 고르면 사용자가 모르는 사이에 엉뚱한 회의가 바뀐다.
     */
    @Test
    void offersBothWhenTwoSchedulesAreEquallyPlausible() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        candidate(first, "주간 회의", START_AT, "slack"),
                        candidate(second, "주간 회의", START_AT.plusHours(1), "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.isAmbiguous()).as("고를 것이 있으면 사용자가 고른다").isTrue();
        assertThat(resolved.candidates())
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(first, second);
    }

    /** 후보를 셋까지만 내민다. 열 개를 내밀면 고르는 일이 다시 어려워진다. */
    @Test
    void offersAtMostTheConfiguredNumberOfCandidates() {
        embeddings.put("주간 회의", MEETING);
        ScheduleTargetCandidate[] many = new ScheduleTargetCandidate[5];
        for (int i = 0; i < many.length; i++) {
            many[i] = candidate(UUID.randomUUID(), "주간 회의", START_AT.plusMinutes(i), "slack");
        }

        ScheduleTargetResolution resolved =
                resolver(many).resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(resolved.candidates()).hasSize(3);
    }

    @Test
    void leavesItUnresolvedWhenNothingIsCloseEnough() {
        embeddings.put("주간 회의", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(candidate(UUID.randomUUID(), "점심 약속", START_AT.plusDays(6), null))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidates())
                .as("문턱을 못 넘은 것은 후보가 아니다 — 내밀면 엉뚱한 일정이 목록에 오른다")
                .isEmpty();
    }

    /** 판정기가 죽었다고 아무거나 고르지 않는다. 제목을 못 재면 같은 날의 아무 일정이나 걸린다. */
    @Test
    void leavesItUnresolvedWhenEmbeddingIsUnavailable() {
        embeddings.failure = new IllegalStateException("model is not loaded");

        ScheduleTargetResolution resolved = resolver(candidate(UUID.randomUUID(), "주간 회의", START_AT, "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.isAmbiguous()).isFalse();
    }

    @Test
    void doesNotLookAtAnythingWhenTheDraftCannotIdentifyAnEvent() {
        List<UUID> asked = new ArrayList<>();
        ScheduleTargetFinder finder = (userId, from, to) -> {
            asked.add(userId);
            return List.of();
        };
        ResolveScheduleTarget resolver = new ResolveScheduleTarget(finder, embeddings, WINDOW, 0.6, 0.7, 0.1, 3);

        assertThat(resolver.resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", null), null, "slack")
                        .isResolved())
                .isFalse();
        assertThat(resolver.resolve(USER_ID, ProposalType.UPDATE, draft(" ", START_AT), null, "slack")
                        .isResolved())
                .isFalse();

        assertThat(asked).as("가릴 단서가 없으면 후보를 꺼내지도 않는다").isEmpty();
    }

    /**
     * 짧은 제목으로 일정을 찾는 것은 비대칭 검색이다. e5는 이때 질의와 찾히는 쪽에 서로 다른 접두어를
     * 요구하고, 한쪽으로 몰아 두면 점수가 조용히 나빠진다.
     */
    @Test
    void embedsTheDraftAsAQueryAndTheCandidatesAsPassages() {
        embeddings.put("주간 회의", MEETING);

        resolver(candidate(UUID.randomUUID(), "주간 회의", START_AT, "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(embeddings.rolesByText.get("주간 회의"))
                .containsExactlyInAnyOrder(EmbeddingRole.QUERY, EmbeddingRole.PASSAGE);
    }

    /** 창 밖은 후보가 되지 못한다. 폭을 정하는 것은 이 유스케이스이고 꺼내는 것은 포트다. */
    @Test
    void asksForCandidatesAroundTheDraftStart() {
        List<OffsetDateTime> bounds = new ArrayList<>();
        ScheduleTargetFinder finder = (userId, from, to) -> {
            bounds.add(from);
            bounds.add(to);
            return List.of();
        };

        new ResolveScheduleTarget(finder, embeddings, WINDOW, 0.6, 0.7, 0.1, 3)
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "slack");

        assertThat(bounds).containsExactly(START_AT.minus(WINDOW), START_AT.plus(WINDOW));
    }

    /**
     * <b>변경은 시각이 둘이다.</b> "내일 일정 다음주 화요일로 옮겨"의 일정은 내일 있지 다음 주에 있지
     * 않다. 바뀐 뒤 시각으로 뒤지면 일정이 없는 자리를 보게 되고, 창 안에 겨우 들어와도 시각 점수가
     * 0이라 출처 없는 직접 입력에서는 제목 만점(0.5)으로도 문턱(0.6)에 닿지 못한다.
     */
    @Test
    void searchesWhereTheEventIsNowNotWhereItIsMovingTo() {
        UUID wanted = UUID.randomUUID();
        OffsetDateTime now = START_AT;
        OffsetDateTime movedTo = START_AT.plusDays(7);
        embeddings.put("회의", MEETING);

        List<OffsetDateTime> bounds = new ArrayList<>();
        ScheduleTargetFinder finder = (userId, from, to) -> {
            bounds.add(from);
            bounds.add(to);
            return List.of(candidate(wanted, "회의", now, null));
        };
        ScheduleTargetResolution resolved = new ResolveScheduleTarget(finder, embeddings, WINDOW, 0.6, 0.7, 0.1, 3)
                .resolve(USER_ID, ProposalType.UPDATE, draft("회의", movedTo), now, "text");

        assertThat(bounds).as("바뀌기 전 시각을 가운데 두고 찾는다").containsExactly(now.minus(WINDOW), now.plus(WINDOW));
        assertThat(resolved.scheduleId()).isEqualTo(wanted);
    }

    /** 출처가 없는 직접 입력이라 제목(0.5)만으로는 문턱을 못 넘는다. 시각이 맞아떨어져야 닿는다. */
    @Test
    void aDirectInputMoveCannotResolveWithoutTheOriginalTime() {
        UUID target = UUID.randomUUID();
        OffsetDateTime now = START_AT;
        OffsetDateTime movedTo = START_AT.plusDays(7);
        embeddings.put("회의", MEETING);

        ResolveScheduleTarget resolver = resolver(candidate(target, "회의", now, null));

        assertThat(resolver.resolve(USER_ID, ProposalType.UPDATE, draft("회의", movedTo), null, "text")
                        .isResolved())
                .as("바뀐 뒤 시각만 알면 제목이 만점이어도 닿지 못한다")
                .isFalse();
        assertThat(resolver.resolve(USER_ID, ProposalType.UPDATE, draft("회의", movedTo), now, "text")
                        .scheduleId())
                .isEqualTo(target);
    }

    /** 취소는 초안의 시각이 이미 그 일정 자신의 것이라, 따로 주지 않아도 그대로 맞는다. */
    @Test
    void fallsBackToTheDraftStartWhenTheInputDidNotSayWhereTheEventIsNow() {
        UUID target = UUID.randomUUID();
        embeddings.put("워크샵", MEETING);

        ScheduleTargetResolution resolved = resolver(candidate(target, "워크샵", START_AT, "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, draft("워크샵", START_AT), null, "slack");

        assertThat(resolved.scheduleId()).isEqualTo(target);
    }

    /**
     * 같은 후보, 같은 점수인데 조치에 따라 갈린다. 제목이 정확히 맞고(0.5) 사흘 반 떨어져 있어(0.15)
     * 0.65다 — 변경의 문턱(0.6)은 넘지만 취소의 문턱(0.7)은 못 넘는다.
     *
     * <p>취소를 비우면 제안이 {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고른다. 지워진
     * 일정은 틀렸다는 사실조차 눈에 띄지 않으므로, 이쪽만 사람을 한 번 더 부른다.
     */
    @Test
    void asksBeforeCancellingWhatItWouldHaveChangedWithoutAsking() {
        UUID target = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);

        ResolveScheduleTarget resolver =
                resolver(candidate(target, "주간 회의", START_AT.plusDays(3).plusHours(12), null));

        assertThat(resolver.resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", START_AT), null, "text")
                        .scheduleId())
                .as("변경은 이 점수로 정해진다")
                .isEqualTo(target);
        assertThat(resolver.resolve(USER_ID, ProposalType.CANCEL, draft("주간 회의", START_AT), null, "text")
                        .isResolved())
                .as("같은 점수라도 취소는 사람에게 묻는다")
                .isFalse();
    }

    /**
     * 날짜만 말한 변경("내일 일정 9월 13일로 옮겨")은 초안의 시작 시각이 비어 있고 {@code targetStartAt}만
     * 찬다. 초안 쪽을 요구하면 그런 변경이 언제나 대상을 못 찾아, 시각을 비워 둘 수 있게 연 것이
     * 그대로 무의미해진다 — 앵커가 하나라도 있으면 찾는다.
     */
    @Test
    void findsTheTargetOfAnUpdateThatOnlyNamesADate() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = resolver(candidate(wanted, "주간 회의", START_AT, "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, draft("주간 회의", null), START_AT, "slack");

        assertThat(resolved.scheduleId()).isEqualTo(wanted);
    }

    private ResolveScheduleTarget resolver(ScheduleTargetCandidate... candidates) {
        return new ResolveScheduleTarget(
                (userId, from, to) -> List.of(candidates), embeddings, WINDOW, 0.6, 0.7, 0.1, 3);
    }

    private static ScheduleTargetCandidate candidate(
            UUID id, String title, OffsetDateTime startAt, String originPlatform) {
        return new ScheduleTargetCandidate(id, title, startAt, originPlatform);
    }

    private static ScheduleDraft draft(String title, OffsetDateTime startAt) {
        return new ScheduleDraft(title, startAt, null, null, false, null, null, null, null, null);
    }

    /** 문장마다 방향을 못박아 코사인을 손으로 정한다. 어느 역할로 떴는지도 함께 기록한다. */
    private static final class FixedEmbeddings implements EmbeddingGateway {

        private final Map<String, List<Float>> byText = new HashMap<>();
        private final Map<String, List<EmbeddingRole>> rolesByText = new HashMap<>();
        private RuntimeException failure;

        private void put(String text, List<Float> vector) {
            byText.put(text, vector);
        }

        @Override
        public String model() {
            return "fixed";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            if (failure != null) {
                throw failure;
            }
            texts.forEach(text -> rolesByText
                    .computeIfAbsent(text, ignored -> new ArrayList<>())
                    .add(role));
            return texts.stream()
                    .map(text -> byText.getOrDefault(text, List.of(0f, 0f)))
                    .toList();
        }
    }
}
