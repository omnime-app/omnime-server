package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;

/**
 * 변경·취소가 어느 확정 일정을 가리키는지 정하는 판정.
 *
 * <p><b>비우는 쪽으로 기운다.</b> 선별 관문과 방향이 반대다 — 그쪽은 막으면 일정이 사라지므로 통과가
 * 안전하지만, 이쪽은 아무거나 고르면 남의 일정이 바뀌므로 비우는 것이 안전하다. 비면 제안이
 * {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고른다.
 */
class ResolveScheduleTargetTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-09-10T09:00:00+09:00");
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-10T15:00:00+09:00");
    private static final OffsetDateTime DAY_START = OffsetDateTime.parse("2026-09-10T00:00:00+09:00");
    private static final OffsetDateTime NEXT_DAY = OffsetDateTime.parse("2026-09-11T00:00:00+09:00");

    /** 같은 뜻 = 같은 방향. 코사인을 손으로 정할 수 있게 2차원으로 둔다. */
    private static final List<Float> MEETING = List.of(1f, 0f);

    private static final List<Float> SIMILAR_MEETING = List.of(0.9f, 0.436f);
    private static final List<Float> LUNCH = List.of(0f, 1f);

    private final FixedEmbeddings embeddings = new FixedEmbeddings();

    @Test
    void picksTheScheduleWhoseQueryAndOriginLineUp() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        candidate(wanted, "주간 회의", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusHours(3), null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("주간 회의"), NOW, origin("slack"));

        assertThat(resolved.scheduleIds()).containsExactly(wanted);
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
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusHours(1), "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack"));

        assertThat(resolved.scheduleIds()).containsExactly(wanted);
    }

    /**
     * <b>제목만 재면 못 찾는 일정이 있다.</b> "발표 준비 자료"가 가리키는 일정의 제목이 "팀 프로젝트"이고
     * 설명이 "최종 발표 자료 준비"인 경우가 실제로 있다.
     */
    @Test
    void readsTheDescriptionToo() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("발표 준비 자료", MEETING);
        embeddings.put("팀 프로젝트 최종 발표 자료 준비", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        new ScheduleTargetCandidate(wanted, "팀 프로젝트", "최종 발표 자료 준비", START_AT, origin("slack"), false),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusHours(1), "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("발표 준비 자료"), NOW, origin("slack"));

        assertThat(resolved.scheduleIds()).containsExactly(wanted);
    }

    /** 비슷한 점수 중에 하나를 집는 것은 동전 던지기다. 틀리면 남의 일정이 바뀐다. */
    @Test
    void offersBothWhenTwoSchedulesAreEquallyPlausible() {
        embeddings.put("회의", MEETING);
        embeddings.put("팀 회의", MEETING);
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        candidate(UUID.randomUUID(), "팀 회의", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "주간 회의", START_AT.plusHours(1), "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack"));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidates()).hasSize(2);
    }

    @Test
    void offersAtMostTheConfiguredNumberOfCandidates() {
        embeddings.put("회의", MEETING);
        embeddings.put("팀 회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("월간 회의", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        2,
                        5,
                        candidate(UUID.randomUUID(), "팀 회의", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "주간 회의", START_AT.plusHours(1), "slack"),
                        candidate(UUID.randomUUID(), "월간 회의", START_AT.plusHours(2), "slack"))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack"));

        assertThat(resolved.candidates()).hasSize(2);
    }

    /** 문턱을 못 넘은 것을 목록에 올리면 "회의 변경" 제안의 후보로 "치과 예약"이 뜬다. */
    @Test
    void leavesItUnresolvedWhenNothingIsCloseEnough() {
        embeddings.put("회의", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(candidate(UUID.randomUUID(), "점심 약속", START_AT, null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidates()).isEmpty();
        assertThat(resolved.notFoundReason()).as("닮은 것조차 없으면 없다고 단정한다").isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.weakCandidates()).isEmpty();
    }

    /** 조회에 걸린 것이 하나도 없으면 없다고 단정한다. 잴 것이 없으므로 임베딩도 부르지 않는다. */
    @Test
    void saysNothingIsThereWhenTheLookupFindsNoSchedule() {
        ScheduleTargetResolution resolved =
                resolver().resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.unresolvedReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(embeddings.roles).as("잴 후보가 없으면 질의도 뜨지 않는다").isEmpty();
    }

    /**
     * 문턱 아래라도 <b>가장 가까운 몇 건</b>은 비슷한 일정으로 싣는다. "PT 미뤄줘"와 "필라테스"처럼 부르는 말이
     * 다르면 문턱을 못 넘는데, 빈손으로 끝내면 사용자는 고를 곳이 없다. 대상으로 정하지는 않는다.
     */
    @Test
    void offersTheClosestFewAsWeakCandidatesWhenNoneCrossTheThreshold() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        embeddings.put("PT", MEETING);
        embeddings.put("필라테스", List.of(0.75f, 0.661f));
        embeddings.put("요가", List.of(0.7f, 0.714f));
        embeddings.put("수영", List.of(0.65f, 0.76f));
        embeddings.put("헬스", List.of(0.6f, 0.8f));
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        candidate(UUID.randomUUID(), "헬스", START_AT, null),
                        candidate(second, "요가", START_AT.plusHours(1), null),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusHours(2), null),
                        candidate(first, "필라테스", START_AT.plusHours(3), null),
                        candidate(third, "수영", START_AT.plusHours(4), null))
                // 메신저 요청이라 질의 몫이 0.75다 — 닮은 정도 0.75 이하는 문턱(0.6)에 못 미친다.
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("PT"), NOW, origin("slack"));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidates()).as("고를 후보는 문턱을 넘은 것뿐이다").isEmpty();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
        assertThat(resolved.weakCandidateIds()).as("점수 순 세 건").containsExactly(first, second, third);
    }

    /** 찾는 도중 고장 난 것은 "없다"가 아니다. 사용자가 설명을 고칠 일이 아니라 다시 찾으면 된다. */
    @Test
    void saysTheLookupFailedWhenEmbeddingIsUnavailable() {
        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(candidate(UUID.randomUUID(), "주간 회의", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        3)
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.LOOKUP_FAILED);
        assertThat(resolved.weakCandidates()).isEmpty();
    }

    /**
     * 하위 작업을 넣을 일정이 할 일 중에는 없고 <b>다른 종류로 있으면</b> 그렇다고 말한다. 모르면 사용자는 설명을
     * 몇 번 고쳐도 같은 자리로 돌아온다 — 하위 작업 후보는 할 일 종류뿐이기 때문이다.
     */
    @Test
    void saysTheScheduleIsNotATodoWhenOnlyAnotherKindMatches() {
        UUID todo = UUID.randomUUID();
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        kindAware(List.of(), List.of(candidate(todo, "발표 준비", START_AT, null))))
                .resolve(USER_ID, ProposalType.ADD_STEPS, dayOf("발표 준비"), NOW, origin(null));

        assertThat(resolved.isResolved()).as("할 일이 아닌 일정에 조용히 넣지 않는다").isFalse();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOT_A_TODO);
        assertThat(resolved.weakCandidateIds()).containsExactly(todo);
    }

    /** 검색어가 없어도 같다. 잴 말이 없으니 걸린 것이 곧 답이고, 그것이 작업이 아니면 그렇게 말한다. */
    @Test
    void saysTheScheduleIsNotATodoEvenWithoutAQuery() {
        UUID todo = UUID.randomUUID();

        ScheduleTargetResolution resolved = resolver(
                        kindAware(List.of(), List.of(candidate(todo, "발표 준비", START_AT, null))))
                .resolve(USER_ID, ProposalType.ADD_STEPS, dayOf(null), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOT_A_TODO);
        assertThat(resolved.weakCandidateIds()).containsExactly(todo);
    }

    /** 할 일에서도 할 일 아닌 것에서도 문턱을 못 넘으면, 비슷한 일정은 둘을 섞어 점수 순으로 싣는다. */
    @Test
    void mixesTodosAndOtherKindsInTheWeakCandidatesByScore() {
        UUID todo = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        embeddings.put("발표", MEETING);
        embeddings.put("발표 리허설", List.of(0.6f, 0.8f));
        embeddings.put("발표 자료", List.of(0.7f, 0.714f));

        ScheduleTargetResolution resolved = resolver(kindAware(
                        List.of(candidate(todo, "발표 리허설", START_AT, null)),
                        List.of(candidate(other, "발표 자료", START_AT, null))))
                .resolve(USER_ID, ProposalType.ADD_STEPS, dayOf("발표"), NOW, origin("slack"));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
        assertThat(resolved.weakCandidateIds()).containsExactly(other, todo);
    }

    /** 할 일 중에서 찾았으면 할 일 아닌 일정은 보지 않는다. 옆 종류가 끼어 답을 흐리면 안 된다. */
    @Test
    void doesNotLookAtOtherKindsWhenATodoMatches() {
        UUID todo = UUID.randomUUID();
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(kindAware(
                        List.of(candidate(todo, "발표 준비", START_AT, null)),
                        List.of(candidate(UUID.randomUUID(), "발표 준비", START_AT, null))))
                .resolve(USER_ID, ProposalType.ADD_STEPS, dayOf("발표 준비"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(todo);
    }

    /** 반복 계열을 대상으로 정했으면 그렇다고 표시한다. 바꾸면 모든 회차가 함께 바뀐다. */
    @Test
    void marksAResolvedRecurringSeries() {
        UUID weekly = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        new ScheduleTargetCandidate(weekly, "주간 회의", null, START_AT, origin(null), true))
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("주간 회의"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(weekly);
        assertThat(resolved.recurring()).isTrue();
    }

    /** 편집자로 함께하는 일정은 고칠 수는 있지만 지울 수는 없다(소유자만). 변경은 찾고, 취소는 없는 것으로 친다. */
    @Test
    void changesButNeverCancelsASharedSchedule() {
        UUID sharedMeeting = UUID.randomUUID();
        embeddings.put("주간 회의", MEETING);
        ScheduleTargetCandidate shared =
                new ScheduleTargetCandidate(sharedMeeting, "주간 회의", null, START_AT, origin(null), false).asShared();

        assertThat(resolver(shared)
                        .resolve(USER_ID, ProposalType.UPDATE, dayOf("주간 회의"), NOW, origin(null))
                        .scheduleIds())
                .containsExactly(sharedMeeting);
        assertThat(resolver(shared)
                        .resolve(USER_ID, ProposalType.CANCEL, dayOf("주간 회의"), NOW, origin(null))
                        .scheduleIds())
                .isEmpty();
    }

    /** 질의를 못 재는 채로 시각만으로 고르면 같은 날의 아무 일정이나 걸린다. */
    @Test
    void leavesItUnresolvedWhenEmbeddingIsUnavailable() {
        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(candidate(UUID.randomUUID(), "주간 회의", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        3)
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
    }

    /**
     * <b>범위 없는 "전부"는 "내 일정 전부"다.</b> 어느 하나를 가리키지 못하므로 조회하지 않는다 —
     * DB에 닿기 전에 걸러야 비용을 쓰지 않는다.
     */
    @Test
    void doesNotLookAtAnythingWhenTheReferenceCannotIdentifyAnEvent() {
        RecordingFinder finder = new RecordingFinder();
        ScheduleReference everything = new ScheduleReference(ReferenceScope.ALL, null, null, null, null, null);

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.CANCEL, everything, NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(finder.calls).as("가리킬 수 없는 조건으로 DB를 뒤지지 않는다").isEmpty();
    }

    /** 질의가 없으면 잴 것이 없다. 조건을 통과한 것이 곧 답이다. */
    @Test
    void skipsEmbeddingWhenThereIsNoQuery() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ScheduleReference everythingTomorrow =
                new ScheduleReference(ReferenceScope.ALL, null, DAY_START, NEXT_DAY, null, null);

        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(
                                candidate(first, "회의", START_AT, null), candidate(second, "점심", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        3)
                .resolve(USER_ID, ProposalType.CANCEL, everythingTomorrow, NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(first, second);
    }

    /**
     * 이름을 대지 않은 요청("내일 일정 미뤄줘")도 후보가 하나면 답이 정해진다. 하나인지 여럿인지는
     * 조회해 봐야 알 수 있으므로 그 전에 버리지 않는다.
     */
    @Test
    void resolvesAnUnnamedTargetWhenOnlyOneScheduleFitsTheRange() {
        UUID only = UUID.randomUUID();
        ScheduleReference unnamed = new ScheduleReference(ReferenceScope.ONE, null, DAY_START, NEXT_DAY, null, null);

        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(candidate(only, "회의", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        3)
                .resolve(USER_ID, ProposalType.UPDATE, unnamed, NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(only);
    }

    /**
     * <b>"전부"가 상한을 넘으면 상한까지만 처리하고 잘렸다고 말한다.</b> 생성과 같은 처리다 —
     * 한 입력에서 일정이 여섯 개 나와도 다섯 개까지만 제안이 되고 잘렸다고 표시된다.
     *
     * <p>후보를 내밀어 고르게 하지 않는다. 사용자는 이미 "전부"라고 말했고, 열두 건 중 다섯을
     * 고르라고 되묻는 것은 그가 하지 않은 결정을 시키는 것이다.
     */
    @Test
    void handlesUpToTheLimitAndSaysItWasCutShort() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ScheduleReference everythingToday =
                new ScheduleReference(ReferenceScope.ALL, null, DAY_START, NEXT_DAY, null, null);

        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(
                                candidate(first, "가", START_AT, null),
                                candidate(second, "나", START_AT, null),
                                candidate(UUID.randomUUID(), "다", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        2,
                        5)
                .resolve(USER_ID, ProposalType.CANCEL, everythingToday, NOW, origin(null));

        assertThat(resolved.scheduleIds()).as("상한까지는 처리한다").containsExactly(first, second);
        assertThat(resolved.isTruncated())
                .as("없으면 화면이 \"이만큼만 처리해요\"를 말할 근거를 잃는다")
                .isTrue();
        assertThat(resolved.candidates()).as("고르라고 되묻지 않는다").isEmpty();
    }

    /** 상한 안에 들어오면 잘린 것이 없다. 있지도 않은 나머지를 말하지 않는다. */
    @Test
    void saysNothingWasCutWhenEverythingFits() {
        ScheduleReference everythingToday =
                new ScheduleReference(ReferenceScope.ALL, null, DAY_START, NEXT_DAY, null, null);

        ScheduleTargetResolution resolved = new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(
                                candidate(UUID.randomUUID(), "가", START_AT, null),
                                candidate(UUID.randomUUID(), "나", START_AT, null)),
                        new BrokenEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        5)
                .resolve(USER_ID, ProposalType.CANCEL, everythingToday, NOW, origin(null));

        assertThat(resolved.scheduleIds()).hasSize(2);
        assertThat(resolved.isTruncated()).isFalse();
    }

    /** 검색어가 붙은 "전부"는 그 안에서 다시 좁혀지고, 통과한 것이 전부 대상이 된다. */
    @Test
    void resolvesEveryMatchWhenTheInputSaidAll() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("팀 회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = resolver(
                        candidate(first, "팀 회의", START_AT, "slack"),
                        candidate(second, "주간 회의", START_AT.plusHours(1), "slack"),
                        candidate(UUID.randomUUID(), "점심 약속", START_AT.plusHours(2), "slack"))
                .resolve(
                        USER_ID,
                        ProposalType.CANCEL,
                        new ScheduleReference(ReferenceScope.ALL, "회의", DAY_START, NEXT_DAY, null, null),
                        NOW,
                        origin("slack"));

        assertThat(resolved.scheduleIds()).containsExactly(first, second);
    }

    /** 잘못 고른 변경은 사용자가 보고 고칠 수 있지만, 잘못 고른 취소는 사라졌다는 사실조차 보이지 않는다. */
    @Test
    void asksBeforeCancellingWhatItWouldHaveChangedWithoutAsking() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);

        ScheduleTargetFinder finder =
                (userId, reference, limit) -> List.of(candidate(UUID.randomUUID(), "주간 팀 미팅", START_AT, null));

        // 메신저 요청 — 질의 몫 0.75. 0.75 * 0.9 = 0.675.
        assertThat(resolver(finder)
                        .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack"))
                        .candidates())
                .as("변경 문턱(0.6)은 넘어 후보가 된다(정할 하한 0.88에는 못 미쳐 고르게 한다)")
                .hasSize(1);
        assertThat(resolver(finder)
                        .resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin("slack"))
                        .notFoundReason())
                .as("같은 점수가 취소 문턱(0.7)은 넘지 못한다")
                .isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
    }

    @Test
    void embedsTheQueryAsAQueryAndTheCandidatesAsPassages() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);

        resolver(candidate(UUID.randomUUID(), "주간 회의", START_AT, null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(embeddings.roles).containsExactly(EmbeddingRole.QUERY, EmbeddingRole.PASSAGE);
    }

    /** 조회 조건은 AI가 말한 그대로 간다. 서버가 기본 기간을 만들어 끼우면 그 밖의 정답을 못 찾는다. */
    @Test
    void passesTheStatedRangeStraightToTheFinder() {
        RecordingFinder finder = new RecordingFinder(candidate(UUID.randomUUID(), "주간 회의", START_AT, null));
        embeddings.put("회의", MEETING);

        resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(finder.calls).hasSize(1);
        assertThat(finder.calls.getFirst().from()).isEqualTo(DAY_START);
        assertThat(finder.calls.getFirst().to()).isEqualTo(NEXT_DAY);
    }

    /**
     * <b>이 클래스가 존재하는 이유.</b> "내일 회의 다음주 화요일로 옮겨"에서 그 회의는 <b>내일</b> 있지
     * 다음 주에 있지 않다.
     *
     * <p>예전 계약은 대상 시각과 새 시각을 한 평면에 담았고, 대상 시각이 비면 새 시각으로 대신했다.
     * 그러면 대상 찾기가 목적지를 뒤져 <b>제안 화면은 "못 찾았다"는데 기록 화면에는 목적지 날짜가
     * 찍히는</b> 상태 불일치가 났다. 지금은 목적지가 {@link ScheduleReference}에 담기지 않으므로
     * 조회에 닿을 경로 자체가 없다 — 이 테스트는 그 사실을 못으로 박는다.
     */
    @Test
    void searchesWhereTheEventIsNowNotWhereItIsMovingTo() {
        UUID here = UUID.randomUUID();
        UUID atTheDestination = UUID.randomUUID();
        RecordingFinder finder = new RecordingFinder(
                candidate(here, "회의", START_AT, null), candidate(atTheDestination, "회의", START_AT.plusDays(5), null));
        embeddings.put("회의", MEETING);

        // 목적지(다음주 화요일)는 changes에 있고 reference에는 들어올 자리가 없다.
        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(finder.calls.getFirst().to())
                .as("조회 범위의 끝은 대상이 있는 날의 끝이지 목적지가 아니다")
                .isEqualTo(NEXT_DAY);
        assertThat(resolved.scheduleIds())
                .as("목적지에도 같은 이름의 일정이 있지만, 대상은 지금 있는 쪽이다")
                .containsExactly(here);
    }

    /**
     * 대상이 언제인지 말하지 않은 요청. <b>기준점은 명령을 내린 시각이지 목적지가 아니다</b> —
     * 그래서 조회 조건에 기간이 붙지 않고, 시각 근접은 {@code now}를 기준으로 매겨진다.
     */
    @Test
    void anchorsOnNowWhenTheInputNeverSaidWhenTheEventIs() {
        UUID soon = UUID.randomUUID();
        RecordingFinder finder = new RecordingFinder(
                candidate(soon, "회의", NOW.plusHours(2), null),
                candidate(UUID.randomUUID(), "회의", NOW.plusDays(30), null));
        embeddings.put("회의", MEETING);

        ScheduleTargetResolution resolved = resolver(finder)
                .resolve(
                        USER_ID,
                        ProposalType.UPDATE,
                        new ScheduleReference(ReferenceScope.ONE, "회의", null, null, null, null),
                        NOW,
                        origin(null));

        assertThat(finder.calls.getFirst().from()).isNull();
        assertThat(finder.calls.getFirst().to()).isNull();
        assertThat(resolved.candidateIds())
                .as("시각 몫은 작아졌지만(0.05) 똑같이 닮았으면 지금에 가까운 쪽이 앞선다")
                .first()
                .isEqualTo(soon);
    }

    /** 하루짜리 범위와 검색어를 든 조건. 대부분의 변경·취소가 이 모양이다. */
    private static ScheduleReference dayOf(String query) {
        return new ScheduleReference(ReferenceScope.ONE, query, DAY_START, NEXT_DAY, null, null);
    }

    private static ScheduleTargetCandidate candidate(
            UUID id, String title, OffsetDateTime startAt, String originPlatform) {
        return candidate(id, title, startAt, originPlatform, null);
    }

    private static ScheduleTargetCandidate candidate(
            UUID id, String title, OffsetDateTime startAt, String originPlatform, String room) {
        return new ScheduleTargetCandidate(id, title, null, startAt, origin(originPlatform, room), false);
    }

    private static InterpretationOrigin origin(String platform) {
        return InterpretationOrigin.of(platform);
    }

    private static InterpretationOrigin origin(String platform, String room) {
        return InterpretationOrigin.of(platform, room);
    }

    /**
     * 공유하기로 들어온 요청이 공유로 만들어진 일정을 가리킬 가능성은 높다. 그 몫이 <b>비긴 것의
     * 차례를 바꾼다</b> — 제목이 똑같이 닮았으면 같은 경로로 들어온 쪽을 앞에 세운다.
     *
     * <p><b>차례만 바꾸고 답을 정하지는 못한다.</b> 사용자 무리에서 이 항이 벌릴 수 있는 폭은
     * {@code (0.4 - 0.2) * 0.25 = 0.05}이고 최소 격차(0.1)보다 작다 — 출처만으로 갈린 둘은 언제나
     * 사용자에게 간다.
     */
    @Test
    void putsTheScheduleFromTheSameSharePathFirstAmongEquals() {
        UUID shared = UUID.randomUUID();
        UUID handMade = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetFinder finder = (userId, reference, limit) ->
                List.of(candidate(handMade, "회의 준비", START_AT, null), candidate(shared, "주간 회의", START_AT, "share"));

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("share"));

        assertThat(resolved.candidates())
                .extracting(ScheduleTargetCandidate::scheduleId)
                .as("같은 경로로 들어온 쪽이 앞에 선다")
                .containsExactly(shared, handMade);
        assertThat(resolved.scheduleIds()).as("출처만으로 갈린 둘은 사용자가 고른다").isEmpty();
    }

    /**
     * <b>앱 안에서 넣은 요청은 출처를 재지 않는다</b>(M1). 예전에는 공유로 만든 일정에 0.2 * 0.25 = 0.05를 얹어 차례를
     * 바꿨지만, 앱 안 요청에서는 출처 몫을 통째로 빼고 유사도만 잰다 — 같은 저울로 재야 메신저에서 온 정답 일정이
     * 깎이지 않는다. 똑같이 닮은 둘은 사용자가 고른다.
     */
    @Test
    void ignoresWhereTheCandidateCameFromForARequestTypedIntoTheApp() {
        UUID shared = UUID.randomUUID();
        UUID handMade = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetFinder finder = (userId, reference, limit) ->
                List.of(candidate(handMade, "회의 준비", START_AT, null), candidate(shared, "주간 회의", START_AT, "share"));

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("text"));

        assertThat(resolved.candidates())
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactlyInAnyOrder(shared, handMade);
        assertThat(resolved.scheduleIds()).isEmpty();
    }

    /**
     * <b>같은 슬랙이라는 것만으로는 부족하다.</b> 방이 열두 개인 사용자에게 제공자 이름은 신호가
     * 아니다 — 같은 방에서 왔다는 것이 제목이 조금 더 닮은 다른 방의 일정을 제친다.
     */
    @Test
    void prefersTheScheduleThatCameFromTheSameRoom() {
        UUID sameRoom = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetFinder finder = (userId, reference, limit) -> List.of(
                candidate(sameRoom, "주간 팀 미팅", START_AT, "slack", "C-TEAM"),
                candidate(UUID.randomUUID(), "회의 준비", START_AT.plusHours(1), "slack", "C-CLUB"));

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack", "C-TEAM"));

        assertThat(resolved.scheduleIds()).containsExactly(sameRoom);
    }

    /**
     * 방 컬럼이 생기기 전에 쌓인 일정은 방을 모른 채로 남고, 되메울 수도 없다. <b>모르는 것은
     * 다르다는 반증이 아니다</b> — 방을 알아낸 쪽이 제목에서 뒤지면 그대로 뒤져야 한다. 이 자리를
     * 낮게 두면 새 축을 켜는 순간 예전 일정이 통째로 밀린다.
     */
    @Test
    void doesNotPunishAScheduleForNotKnowingItsRoom() {
        UUID roomUnknown = UUID.randomUUID();
        UUID sameRoom = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetFinder finder = (userId, reference, limit) -> List.of(
                candidate(sameRoom, "주간 팀 미팅", START_AT, "slack", "C-TEAM"),
                candidate(roomUnknown, "회의 준비", START_AT, "slack", null));

        assertThat(resolver(finder)
                        .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack", "C-TEAM"))
                        .candidates())
                .extracting(ScheduleTargetCandidate::scheduleId)
                .as("제목이 더 닮은 쪽이 방을 모른다는 이유로 밀리지 않는다")
                .containsExactly(roomUnknown, sameRoom);
    }

    /** 연동 출처가 맞으면 제목이 조금 덜 닮은 쪽도 뒤집는다. 같은 메신저에서 왔다는 것은 강한 신호다. */
    @Test
    void letsAConnectedOriginOverturnACloserTitle() {
        UUID wanted = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        candidate(wanted, "주간 팀 미팅", START_AT, "slack"),
                        candidate(UUID.randomUUID(), "회의 준비", START_AT.plusHours(1), null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("slack"));

        assertThat(resolved.scheduleIds()).containsExactly(wanted);
    }

    /**
     * <b>같은 자리에서 공유하기는 뒤집지 못한다.</b> 연동 출처가 같다는 것은 같은 메신저에서 왔다는
     * 뜻이지만, 공유가 같다는 것은 둘 다 밖에서 왔다는 뜻뿐이다 — 어느 앱이었는지는 양쪽 다 모른다.
     * 거친 신호가 제목을 이기면 남의 일정이 바뀐다.
     */
    @Test
    void doesNotLetTheSharePathOverturnACloserTitle() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);
        embeddings.put("회의 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        candidate(UUID.randomUUID(), "주간 팀 미팅", START_AT, "share"),
                        candidate(UUID.randomUUID(), "회의 준비", START_AT.plusHours(1), null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin("share"));

        assertThat(resolved.scheduleIds()).as("고르는 일은 사람의 몫으로 남는다").isEmpty();
        assertThat(resolved.candidates()).hasSize(2);
    }

    /** "내일 발표 준비"인데 실제로는 모레다. 말한 날이 비었으면 앞뒤로 넓혀 보되, 찾은 것을 대상으로 정하지 않는다. */
    @Test
    void widensAnEmptyStatedDayButOnlyOffersWhatItFindsThere() {
        UUID dayAfter = UUID.randomUUID();
        RecordingFinder finder = new RecordingFinder(candidate(dayAfter, "발표 준비", START_AT.plusDays(2), null));
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("발표 준비"), NOW, origin(null));

        assertThat(finder.calls).hasSize(2);
        assertThat(finder.calls.get(1).from()).isEqualTo(DAY_START.minusDays(3));
        assertThat(finder.calls.get(1).to()).isEqualTo(NEXT_DAY.plusDays(3));
        assertThat(resolved.isResolved()).as("말한 날이 아니므로 문턱을 넘어도 정하지 않는다").isFalse();
        assertThat(resolved.candidates()).isEmpty();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
        assertThat(resolved.weakCandidateIds()).containsExactly(dayAfter);
        assertThat(resolved.searchWidened()).isTrue();
        assertThat(resolved.unresolvedReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
    }

    @Test
    void saysNothingIsThereWhenTheWiderRangeIsEmptyToo() {
        RecordingFinder finder = new RecordingFinder(candidate(UUID.randomUUID(), "발표 준비", START_AT.plusDays(9), null));
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.CANCEL, dayOf("발표 준비"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.searchWidened()).isFalse();
        assertThat(resolved.weakCandidates()).isEmpty();
    }

    @Test
    void keepsOnlyTheCloseOnesFromTheWiderRange() {
        RecordingFinder finder = new RecordingFinder(candidate(UUID.randomUUID(), "점심 약속", START_AT.plusDays(1), null));
        embeddings.put("발표 준비", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("발표 준비"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).as("넓혀 찾은 것도 하한은 넘어야 한다").isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.searchWidened()).isFalse();
    }

    /** 말한 날에 일정이 있으면 그 안에서 판정한다. 넓히는 것은 그 날이 비었을 때뿐이다. */
    @Test
    void doesNotWidenWhenTheStatedDayHasSchedules() {
        RecordingFinder finder = new RecordingFinder(
                candidate(UUID.randomUUID(), "점심 약속", START_AT, null),
                candidate(UUID.randomUUID(), "발표 준비", START_AT.plusDays(1), null));
        embeddings.put("발표 준비", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved =
                resolver(finder).resolve(USER_ID, ProposalType.UPDATE, dayOf("발표 준비"), NOW, origin(null));

        assertThat(finder.calls).hasSize(1);
        assertThat(resolved.searchWidened()).isFalse();
    }

    /** 날짜를 말하지 않았으면 넓힐 기간도 없다. */
    @Test
    void doesNotWidenWithoutAStatedRange() {
        RecordingFinder finder = new RecordingFinder();
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(finder)
                .resolve(
                        USER_ID,
                        ProposalType.UPDATE,
                        new ScheduleReference(ReferenceScope.ONE, "발표 준비", null, null, null, null),
                        NOW,
                        origin(null));

        assertThat(finder.calls).hasSize(1);
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.searchWidened()).isFalse();
    }

    /** 잴 말이 없는 요청("내일 일정 미뤄줘")이 넓혀 찾으면 말한 날에 가까운 것부터 내민다. */
    @Test
    void offersTheNearestWhenWideningWithoutAQuery() {
        UUID near = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        RecordingFinder finder = new RecordingFinder(
                candidate(far, "점심 약속", START_AT.minusDays(3), null),
                candidate(near, "치과", START_AT.plusDays(1), null));

        ScheduleTargetResolution resolved = resolver(finder)
                .resolve(
                        USER_ID,
                        ProposalType.UPDATE,
                        new ScheduleReference(ReferenceScope.ONE, null, DAY_START, NEXT_DAY, null, null),
                        NOW,
                        origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.weakCandidateIds()).containsExactly(near, far);
        assertThat(resolved.searchWidened()).isTrue();
    }

    /** 하위 작업은 할 일이 아닌 일정까지 비었을 때만 넓힌다. 할 일 아닌 일정이 있으면 "할 일이 아니라서"가 답이다. */
    @Test
    void widensStepsOnlyWhenNeitherTodosNorOtherSchedulesAreThere() {
        UUID other = UUID.randomUUID();
        embeddings.put("발표 준비", MEETING);

        ScheduleTargetResolution resolved = resolver(
                        kindAware(List.of(), List.of(candidate(other, "발표 준비", START_AT, null))))
                .resolve(USER_ID, ProposalType.ADD_STEPS, dayOf("발표 준비"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOT_A_TODO);
        assertThat(resolved.searchWidened()).isFalse();
    }

    /**
     * 날짜를 말하지 않은 "회의 취소"는 앞으로 올 회의를 가리킬 가능성이 높다. 지난 회의와 다음 회의가 똑같이 닮고
     * 똑같이 가까우면 다음 회의가 이긴다.
     */
    @Test
    void prefersTheUpcomingOneWhenNoDateWasSaid() {
        UUID past = UUID.randomUUID();
        UUID upcoming = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = penalizing(
                        0.2,
                        candidate(past, "주간 회의", NOW.minusDays(1), null),
                        candidate(upcoming, "주간 회의", NOW.plusDays(1), null))
                .resolve(USER_ID, ProposalType.UPDATE, undated("회의"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(upcoming);
    }

    @Test
    void ranksACompletedTodoBelowAnOpenOne() {
        UUID done = UUID.randomUUID();
        UUID open = UUID.randomUUID();
        embeddings.put("보고서", MEETING);
        embeddings.put("보고서 제출", MEETING);

        ScheduleTargetResolution resolved = penalizing(
                        0.2,
                        new ScheduleTargetCandidate(
                                done,
                                "보고서 제출",
                                null,
                                NOW.plusDays(1),
                                NOW.plusDays(1),
                                false,
                                origin(null),
                                false,
                                true),
                        candidate(open, "보고서 제출", NOW.plusDays(1), null))
                .resolve(USER_ID, ProposalType.UPDATE, undated("보고서"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(open);
    }

    /** 날짜를 말했으면 그 날이 답이다. 지난 날을 말했어도 낮추지 않는다. */
    @Test
    void doesNotPenalizeThePastWhenADateWasSaid() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = penalizing(
                        0.2,
                        candidate(UUID.randomUUID(), "주간 회의", NOW.minusHours(3), null),
                        candidate(UUID.randomUUID(), "주간 회의", NOW.plusHours(3), null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.isResolved()).as("둘은 여전히 비긴다").isFalse();
        assertThat(resolved.candidates()).hasSize(2);
    }

    /** 오늘 종일 일정은 0시에 시작했어도 아직 지난 일정이 아니다. 반복 계열도 다음 회차가 있다. */
    @Test
    void doesNotCountTodaysAllDayScheduleOrASeriesAsFinished() {
        ScheduleTargetCandidate allDayToday = new ScheduleTargetCandidate(
                UUID.randomUUID(), "휴가", null, DAY_START, null, true, origin(null), false, false);
        ScheduleTargetCandidate series = new ScheduleTargetCandidate(
                UUID.randomUUID(),
                "주간 회의",
                null,
                NOW.minusDays(30),
                NOW.minusDays(30),
                false,
                origin(null),
                true,
                false);
        ScheduleTargetCandidate yesterday = new ScheduleTargetCandidate(
                UUID.randomUUID(),
                "회의",
                null,
                NOW.minusDays(1),
                NOW.minusDays(1).plusHours(1),
                false,
                origin(null),
                false,
                false);

        assertThat(allDayToday.finishedBefore(NOW)).isFalse();
        assertThat(series.finishedBefore(NOW)).isFalse();
        assertThat(yesterday.finishedBefore(NOW)).isTrue();
    }

    /** 정한 대상과 내민 후보마다 찾을 때의 시각을 남긴다. 수락할 때 그사이 바뀌었는지 견주는 기준이다. */
    @Test
    void remembersWhenEachTargetAndCandidateWasWhenFound() {
        UUID wanted = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("팀 회의", MEETING);
        ScheduleTargetCandidate allDay = new ScheduleTargetCandidate(
                wanted, "주간 회의", null, DAY_START, NEXT_DAY, true, origin(null), false, false);

        ScheduleTargetResolution resolved =
                resolver(allDay).resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin(null));
        ScheduleTargetResolution offered = resolver(
                        candidate(first, "주간 회의", START_AT, null), candidate(second, "팀 회의", START_AT, null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.snapshots())
                .containsExactly(Map.entry(wanted, new TargetSnapshot(DAY_START, NEXT_DAY, true)));
        assertThat(offered.snapshots()).containsOnlyKeys(first, second);
        assertThat(offered.searchOf(dayOf("회의"), origin(null)).snapshots()).isEqualTo(offered.snapshots());
    }

    /** "전부" 취소가 상한에서 잘리면 남겨 둔 수를 싣는다. 이어서 불러오기의 근거다. */
    @Test
    void countsWhatAnEverythingCancelLeftBehind() {
        List<ScheduleTargetCandidate> eight = IntStream.range(0, 8)
                .mapToObj(hour -> candidate(UUID.randomUUID(), "회의 " + hour, START_AT.plusMinutes(hour), null))
                .toList();

        ScheduleTargetResolution resolved = resolver(eight.toArray(ScheduleTargetCandidate[]::new))
                .resolve(
                        USER_ID,
                        ProposalType.CANCEL,
                        new ScheduleReference(ReferenceScope.ALL, null, DAY_START, NEXT_DAY, null, null),
                        NOW,
                        origin(null));

        assertThat(resolved.scheduleIds()).hasSize(5);
        assertThat(resolved.isTruncated()).isTrue();
        assertThat(resolved.remainingCount()).isEqualTo(3);
        assertThat(resolved.searchOf(dayOf("회의"), origin(null)).remainingCount())
                .isEqualTo(3);
    }

    /** 뺄 일정은 없는 것으로 친다. 뺄 만큼 더 읽어 상한이 빠진 자리만큼 줄지 않게 한다. */
    @Test
    void leavesOutTheExcludedSchedulesAndReadsThatManyMore() {
        List<ScheduleTargetCandidate> seven = IntStream.range(0, 7)
                .mapToObj(hour -> candidate(UUID.randomUUID(), "회의 " + hour, START_AT.plusMinutes(hour), null))
                .toList();
        List<Integer> limits = new ArrayList<>();
        ScheduleTargetFinder finder = (userId, reference, limit) -> {
            limits.add(limit);
            return seven.stream().limit(limit).toList();
        };
        java.util.Set<UUID> shown = seven.subList(0, 5).stream()
                .map(ScheduleTargetCandidate::scheduleId)
                .collect(java.util.stream.Collectors.toSet());

        ScheduleTargetResolution resolved = resolver(finder)
                .resolve(
                        USER_ID,
                        ProposalType.CANCEL,
                        new ScheduleReference(ReferenceScope.ALL, null, DAY_START, NEXT_DAY, null, null),
                        NOW,
                        origin(null),
                        shown);

        assertThat(resolved.scheduleIds())
                .containsExactly(seven.get(5).scheduleId(), seven.get(6).scheduleId());
        assertThat(limits).containsExactly(25);
    }

    /** 앱 안 요청이 날짜를 말했으면 점수는 유사도 그대로다(1.0 · 유사도). 0.9면 하한 0.88도 넘어 정해진다. */
    @Test
    void scoresAnInAppRequestWithARangeBySimilarityAlone() {
        UUID meeting = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);

        ScheduleTargetResolution resolved = resolver(candidate(meeting, "주간 팀 미팅", START_AT, null))
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin("text"));

        assertThat(resolved.scheduleIds())
                .as("예전 식(0.75 · 0.9 = 0.675)이면 취소 문턱에 못 닿았다")
                .containsExactly(meeting);
    }

    /** 메신저 요청은 그대로다 — 같은 후보가 0.75 · 0.9 = 0.675로 재진다. */
    @Test
    void leavesAMessengerRequestOnTheOldWeights() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);

        ScheduleTargetResolution resolved = resolver(candidate(UUID.randomUUID(), "주간 팀 미팅", START_AT, null))
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin("slack", "C-TEAM"));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
    }

    /**
     * 앱 안 요청이 날짜를 말하지 않았으면 0.95 · 유사도 + 0.05 · 시각이다. 이름이 맞는 먼 일정이 이름이 덜 맞는 가까운
     * 일정을 앞선다 — 예전 식(0.6 + 0.2 시각)에서는 가까운 쪽이 이겼다.
     */
    @Test
    void letsTheNameOutweighTheDayForAnUndatedInAppRequest() {
        UUID namedFar = UUID.randomUUID();
        UUID nearish = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        embeddings.put("주간 팀 미팅", SIMILAR_MEETING);

        ScheduleTargetResolution resolved = resolver(
                        candidate(nearish, "주간 팀 미팅", NOW.plusHours(1), null),
                        candidate(namedFar, "주간 회의", NOW.plusDays(6), null))
                .resolve(USER_ID, ProposalType.UPDATE, undated("회의"), NOW, origin(null));

        assertThat(resolved.candidateIds()).containsExactly(namedFar, nearish);
        assertThat(resolved.isResolved()).as("둘의 차(약 0.05)가 격차 0.1에 못 미친다").isFalse();
    }

    /** 후보가 하나뿐이어도 1위 점수가 하한(0.88)에 못 미치면 정하지 않고 고르게 한다. 뗄 2위가 없던 구멍이다. */
    @Test
    void offersASingleCandidateBelowTheConfirmFloor() {
        UUID only = UUID.randomUUID();
        embeddings.put("필라테스", MEETING);
        embeddings.put("헬스장 등록 상담", List.of(0.85f, 0.5268f));

        ScheduleTargetResolution resolved = resolver(candidate(only, "헬스장 등록 상담", START_AT, null))
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("필라테스"), NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidateIds()).containsExactly(only);
        assertThat(resolved.unresolvedReason()).isEqualTo(ProposalReviewReason.TARGET_AMBIGUOUS);
    }

    /** 2위를 격차 이상 떼었어도 1위가 하한에 못 미치면 정하지 않는다. */
    @Test
    void offersInsteadOfConfirmingAMarginWinBelowTheFloor() {
        UUID best = UUID.randomUUID();
        UUID runnerUp = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("팀 회의 준비", List.of(0.87f, 0.4931f));
        embeddings.put("회의실 예약", List.of(0.7f, 0.7141f));

        ScheduleTargetResolution resolved = resolver(
                        candidate(best, "팀 회의 준비", START_AT, null),
                        candidate(runnerUp, "회의실 예약", START_AT.plusHours(1), null))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.isResolved())
                .as("0.87 − 0.70 = 0.17은 격차를 넘지만 0.87 < 0.88")
                .isFalse();
        assertThat(resolved.candidateIds()).containsExactly(best, runnerUp);
    }

    /** "전부"에 걸린 것이 하나뿐이면 하나를 정하는 것과 같아서 같은 하한을 건다. 여럿이면 그대로다. */
    @Test
    void appliesTheFloorToAnEverythingRequestThatCaughtOnlyOne() {
        UUID only = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("회의실 정리", List.of(0.8f, 0.6f));
        ScheduleReference everything = new ScheduleReference(ReferenceScope.ALL, "회의", DAY_START, NEXT_DAY, null, null);

        ScheduleTargetResolution resolved = resolver(candidate(only, "회의실 정리", START_AT, null))
                .resolve(USER_ID, ProposalType.CANCEL, everything, NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.candidateIds()).containsExactly(only);
    }

    private static ScheduleReference undated(String query) {
        return new ScheduleReference(ReferenceScope.ONE, query, null, null, null, null);
    }

    private ResolveScheduleTarget penalizing(double pastPenalty, ScheduleTargetCandidate... candidates) {
        return new ResolveScheduleTarget(
                (userId, reference, limit) -> List.of(candidates),
                embeddings,
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                3,
                0.35,
                3,
                3,
                pastPenalty,
                BlockedTargetLookup.NONE,
                0.88);
    }

    private ResolveScheduleTarget blocking(BlockedTargetLookup blocked, ScheduleTargetFinder finder) {
        return new ResolveScheduleTarget(
                finder, embeddings, Duration.ofDays(7), 0.6, 0.7, 0.1, 20, 5, 3, 0.35, 3, 3, 0.1, blocked, 0.88);
    }

    /** 공휴일은 후보가 아니라 찾기는 "없다"로 끝난다. 검색어가 공휴일 이름이면 그렇다고 싣는다. */
    @Test
    void saysTheQueryNamedAHolidayWhenNothingWasFound() {
        List<OffsetDateTime[]> asked = new ArrayList<>();
        BlockedTargetLookup blocked = (userId, from, to) -> {
            asked.add(new OffsetDateTime[] {from, to});
            return List.of(BlockedMatch.holiday("추석"), BlockedMatch.imported("추석 선물 예약", "네이버 예약"));
        };

        ScheduleTargetResolution resolved = blocking(blocked, new RecordingFinder())
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("추석 연휴"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.blockedMatch()).isEqualTo(BlockedMatch.holiday("추석"));
        assertThat(asked.getFirst()).as("말한 기간 그대로 본다").containsExactly(DAY_START, NEXT_DAY);
        assertThat(resolved.searchOf(dayOf("추석 연휴"), origin(null)).blockedMatch())
                .isEqualTo(BlockedMatch.holiday("추석"));
    }

    @Test
    void saysTheQueryNamedAnImportedSchedule() {
        BlockedTargetLookup blocked = (userId, from, to) -> List.of(BlockedMatch.imported("강남 헤어살롱 예약", "네이버 예약"));
        embeddings.put("헤어살롱 예약", MEETING);
        embeddings.put("점심 약속", LUNCH);

        ScheduleTargetResolution resolved = blocking(
                        blocked, new RecordingFinder(candidate(UUID.randomUUID(), "점심 약속", START_AT, null)))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("헤어살롱 예약"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.blockedMatch().kind()).isEqualTo(BlockedMatch.Kind.IMPORTED);
        assertThat(resolved.blockedMatch().provider()).isEqualTo("네이버 예약");
    }

    /** 대상을 찾았거나 고를 후보가 있으면 보지 않는다. 이름이 겹쳐도 사용자가 가리킨 것은 찾은 쪽이다. */
    @Test
    void doesNotLookForBlockedSchedulesWhenSomethingWasFound() {
        UUID meeting = UUID.randomUUID();
        BlockedTargetLookup blocked = (userId, from, to) -> {
            throw new AssertionError("찾았으면 묻지 않는다");
        };
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);

        ScheduleTargetResolution resolved = blocking(
                        blocked, new RecordingFinder(candidate(meeting, "주간 회의", START_AT, null)))
                .resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(meeting);
        assertThat(resolved.blockedMatch()).isNull();
    }

    @Test
    void leavesItOutWhenNoNameMatches() {
        BlockedTargetLookup blocked = (userId, from, to) -> List.of(BlockedMatch.holiday("개천절"));

        ScheduleTargetResolution resolved = blocking(blocked, new RecordingFinder())
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("팀 워크숍"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.blockedMatch()).isNull();
    }

    /** 덧붙이는 한 줄이다. 못 읽어도 찾기 결과는 그대로 나간다. */
    @Test
    void keepsTheResultWhenTheBlockedLookupFails() {
        BlockedTargetLookup broken = (userId, from, to) -> {
            throw new IllegalStateException("공휴일 표를 못 읽었다");
        };

        ScheduleTargetResolution resolved = blocking(broken, new RecordingFinder())
                .resolve(USER_ID, ProposalType.CANCEL, dayOf("추석"), NOW, origin(null));

        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(resolved.blockedMatch()).isNull();
    }

    /** 날짜를 말하지 않았으면 지금부터 앞뒤 몇 달을 본다. */
    @Test
    void looksAroundNowWhenNoDateWasSaid() {
        List<OffsetDateTime[]> asked = new ArrayList<>();
        BlockedTargetLookup blocked = (userId, from, to) -> {
            asked.add(new OffsetDateTime[] {from, to});
            return List.of();
        };

        blocking(blocked, new RecordingFinder())
                .resolve(USER_ID, ProposalType.CANCEL, undated("추석"), NOW, origin(null));

        assertThat(asked.getFirst()).containsExactly(NOW.minusDays(30), NOW.plusDays(90));
    }

    /**
     * <b>날짜 없이 이름만 말하면 가까운 20건 밖의 일정도 찾는다.</b> 석 달 뒤의 "PT"는 가까운 순 조회에 들지 못한다 —
     * 저장된 의미 벡터가 그것을 더 모으고, 합친 것 전부가 평소처럼 점수를 받는다.
     */
    @Test
    void findsAFarScheduleByItsStoredMeaningWhenNoDateWasSaid() {
        UUID far = UUID.randomUUID();
        embeddings.put("PT", MEETING);
        embeddings.put("점심 약속", LUNCH);
        embeddings.put("PT 수업", MEETING);
        MeaningFinder finder = new MeaningFinder(
                List.of(candidate(UUID.randomUUID(), "점심 약속", START_AT, null)),
                List.of(
                        new ScheduleMeaningVector(UUID.randomUUID(), new float[] {0f, 1f}),
                        new ScheduleMeaningVector(far, new float[] {1f, 0f})),
                List.of(candidate(far, "PT 수업", NOW.plusDays(90), null)));

        ScheduleTargetResolution resolved =
                meaningResolver(finder, 20).resolve(USER_ID, ProposalType.CANCEL, undated("PT"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(far);
        assertThat(finder.askedIds.getFirst()).as("닮은 순으로 읽는다").first().isEqualTo(far);
    }

    /** 가까운 순으로 이미 들어온 일정은 다시 읽지 않고, 더 모으는 수는 설정을 넘지 않는다. */
    @Test
    void recallsOnlyNewSchedulesUpToTheLimit() {
        UUID near = UUID.randomUUID();
        UUID best = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        embeddings.put("PT", MEETING);
        MeaningFinder finder = new MeaningFinder(
                List.of(candidate(near, "PT 상담", START_AT, null)),
                List.of(
                        new ScheduleMeaningVector(near, new float[] {1f, 0f}),
                        new ScheduleMeaningVector(second, new float[] {0.6f, 0.8f}),
                        new ScheduleMeaningVector(best, new float[] {0.9f, 0.436f})),
                List.of());

        meaningResolver(finder, 1).resolve(USER_ID, ProposalType.UPDATE, undated("PT"), NOW, origin(null));

        assertThat(finder.askedIds).containsExactly(List.of(best));
    }

    /** 날짜를 말했으면 그 날이 답이다. 이름으로 더 모으지 않는다 — 그 밖의 일정은 사용자가 말한 날이 아니다. */
    @Test
    void doesNotRecallByMeaningWhenADateWasSaid() {
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        MeaningFinder finder = new MeaningFinder(
                List.of(candidate(UUID.randomUUID(), "주간 회의", START_AT, null)),
                List.of(new ScheduleMeaningVector(UUID.randomUUID(), new float[] {1f, 0f})),
                List.of());

        meaningResolver(finder, 20).resolve(USER_ID, ProposalType.UPDATE, dayOf("회의"), NOW, origin(null));

        assertThat(finder.vectorCalls).isZero();
    }

    /**
     * 말한 기간을 넓혀도 비었으면 이름이 닮은 일정을 날짜와 무관하게 찾되 <b>대상으로 정하지 않는다</b> — 사용자가 말한
     * 날이 아니다. 넓혀서 찾은 것과 같이 "비슷한 일정"으로만 내민다.
     */
    @Test
    void offersAMeaningMatchOnlyAsNearbyWhenTheSaidPeriodIsEmpty() {
        UUID elsewhere = UUID.randomUUID();
        embeddings.put("회의", MEETING);
        embeddings.put("주간 회의", MEETING);
        MeaningFinder finder = new MeaningFinder(
                List.of(),
                List.of(new ScheduleMeaningVector(elsewhere, new float[] {1f, 0f})),
                List.of(candidate(elsewhere, "주간 회의", START_AT.plusDays(20), null)));

        ScheduleTargetResolution resolved =
                meaningResolver(finder, 20).resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin(null));

        assertThat(resolved.isResolved()).isFalse();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
        assertThat(resolved.weakCandidateIds()).containsExactly(elsewhere);
    }

    /** 벡터를 못 읽어도 찾기를 막지 않는다. 가까운 것만으로 계속한다. */
    @Test
    void carriesOnWithTheNearestWhenStoredMeaningsAreUnavailable() {
        UUID near = UUID.randomUUID();
        embeddings.put("PT", MEETING);
        embeddings.put("PT 상담", MEETING);
        ScheduleTargetFinder broken =
                new MeaningFinder(List.of(candidate(near, "PT 상담", START_AT, null)), null, List.of());

        ScheduleTargetResolution resolved =
                meaningResolver(broken, 20).resolve(USER_ID, ProposalType.UPDATE, undated("PT"), NOW, origin(null));

        assertThat(resolved.scheduleIds()).containsExactly(near);
    }

    /**
     * 관련 하한 — "모레 회의 취소"인데 그날은 치과 예약뿐이다. 점수 문턱(0.6)은 넘지만 검색어와 닮지 않아(유사도 0.8 < 0.82) 고를
     * 후보로도 내밀지 않는다. 하한이 없으면 지금까지처럼 내민다.
     */
    @Test
    void doesNotOfferTheDaysUnrelatedSchedulesBelowTheRelevanceFloor() {
        embeddings.put("회의", List.of(1f, 0f));
        embeddings.put("치과 예약", List.of(0.8f, 0.6f));
        MeaningFinder finder =
                new MeaningFinder(List.of(candidate(UUID.randomUUID(), "치과 예약", START_AT, null)), List.of(), List.of());

        ScheduleTargetResolution without =
                floorResolver(finder, 0).resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin(null));
        ScheduleTargetResolution with =
                floorResolver(finder, 0.82).resolve(USER_ID, ProposalType.CANCEL, dayOf("회의"), NOW, origin(null));

        assertThat(without.candidates()).as("지금까지는 그날의 아무 일정이나 내밀었다").hasSize(1);
        assertThat(with.isResolved()).isFalse();
        assertThat(with.candidates()).isEmpty();
        assertThat(with.notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
    }

    /**
     * 말한 날에 닮은 것이 없으면 날짜를 빼고 이름이 닮은 일정을 찾아 <b>비슷한 일정으로만</b> 내민다 — 모델이 날짜를 말하지 않은 문장에
     * 오늘을 지어내도("건강검진 취소" → 오늘) 건강검진을 보여 준다. 정하지는 않는다.
     */
    @Test
    void offersAMatchingScheduleOutsideTheStatedDayWhenNothingThereMatches() {
        UUID checkup = UUID.randomUUID();
        embeddings.put("건강검진", List.of(1f, 0f));
        embeddings.put("치과 예약", List.of(0.8f, 0.6f));
        MeaningFinder finder = new MeaningFinder(
                List.of(candidate(UUID.randomUUID(), "치과 예약", START_AT, null)),
                List.of(new ScheduleMeaningVector(checkup, new float[] {1f, 0f})),
                List.of(candidate(checkup, "건강검진", START_AT.plusDays(18), null)));

        ScheduleTargetResolution resolved =
                floorResolver(finder, 0.82).resolve(USER_ID, ProposalType.CANCEL, dayOf("건강검진"), NOW, origin(null));

        assertThat(resolved.isResolved()).as("말한 날이 아니므로 정하지 않는다").isFalse();
        assertThat(resolved.notFoundReason()).isEqualTo(TargetNotFoundReason.NO_CLOSE_MATCH);
        assertThat(resolved.weakCandidateIds()).containsExactly(checkup);
    }

    private ResolveScheduleTarget floorResolver(ScheduleTargetFinder finder, double relevanceFloor) {
        return new ResolveScheduleTarget(
                finder,
                embeddings,
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                3,
                0.35,
                3,
                3,
                0.1,
                BlockedTargetLookup.NONE,
                0.88,
                5000,
                20,
                RecentScheduleLookup.NONE,
                Duration.ofMinutes(30),
                Duration.ofDays(1),
                relevanceFloor);
    }

    private ResolveScheduleTarget meaningResolver(ScheduleTargetFinder finder, int meaningLimit) {
        return new ResolveScheduleTarget(
                finder,
                embeddings,
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                3,
                0.35,
                3,
                3,
                0.1,
                BlockedTargetLookup.NONE,
                0.88,
                5000,
                meaningLimit);
    }

    /** 가까운 순 조회와 저장된 의미 벡터를 따로 돌려주는 조회. 벡터가 {@code null}이면 읽기가 실패한다. */
    private static final class MeaningFinder implements ScheduleTargetFinder {

        private final List<ScheduleTargetCandidate> nearest;
        private final List<ScheduleMeaningVector> vectors;
        private final List<ScheduleTargetCandidate> stored;
        private final List<List<UUID>> askedIds = new ArrayList<>();
        private int vectorCalls;

        private MeaningFinder(
                List<ScheduleTargetCandidate> nearest,
                List<ScheduleMeaningVector> vectors,
                List<ScheduleTargetCandidate> stored) {
            this.nearest = nearest;
            this.vectors = vectors;
            this.stored = stored;
        }

        @Override
        public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
            return nearest;
        }

        @Override
        public List<ScheduleMeaningVector> findMeaningVectors(
                UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
            vectorCalls++;
            if (vectors == null) {
                throw new IllegalStateException("벡터를 못 읽었다");
            }
            return vectors;
        }

        @Override
        public List<ScheduleTargetCandidate> findCandidatesByIds(
                UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
            askedIds.add(scheduleIds);
            return stored.stream()
                    .filter(candidate -> scheduleIds.contains(candidate.scheduleId()))
                    .toList();
        }
    }

    private ResolveScheduleTarget resolver(ScheduleTargetCandidate... candidates) {
        return resolver(3, 5, candidates);
    }

    private ResolveScheduleTarget resolver(
            int maximumCandidates, int maximumTargets, ScheduleTargetCandidate... candidates) {
        return resolver((userId, reference, limit) -> List.of(candidates), maximumCandidates, maximumTargets);
    }

    private ResolveScheduleTarget resolver(ScheduleTargetFinder finder) {
        return resolver(finder, 3, 5);
    }

    private ResolveScheduleTarget resolver(ScheduleTargetFinder finder, int maximumCandidates, int maximumTargets) {
        return new ResolveScheduleTarget(
                finder, embeddings, Duration.ofDays(7), 0.6, 0.7, 0.1, 20, maximumTargets, maximumCandidates);
    }

    /** 성격을 아는 조회. 할 일과 할 일 아닌 일정을 따로 돌려준다. */
    private static ScheduleTargetFinder kindAware(
            List<ScheduleTargetCandidate> tasks, List<ScheduleTargetCandidate> others) {
        return new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                List<ScheduleTargetCandidate> all = new ArrayList<>(tasks);
                all.addAll(others);
                return all;
            }

            @Override
            public List<ScheduleTargetCandidate> findTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return tasks;
            }

            @Override
            public List<ScheduleTargetCandidate> findNonTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return others;
            }
        };
    }

    /** 어떤 조건으로 조회했는지를 붙잡아 둔다. 목적지가 조회에 섞이지 않았음을 여기서 확인한다. */
    private static final class RecordingFinder implements ScheduleTargetFinder {

        private final List<ScheduleReference> calls = new ArrayList<>();
        private final List<ScheduleTargetCandidate> found;

        private RecordingFinder(ScheduleTargetCandidate... found) {
            this.found = List.of(found);
        }

        /** 진짜 조회처럼 <b>기간으로 먼저 거른다.</b> 그 걸러짐이 이 클래스가 지키려는 성질이다. */
        @Override
        public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
            calls.add(reference);
            return found.stream()
                    .filter(candidate ->
                            reference.from() == null || !candidate.startAt().isBefore(reference.from()))
                    .filter(candidate ->
                            reference.to() == null || candidate.startAt().isBefore(reference.to()))
                    .limit(limit)
                    .toList();
        }
    }

    private static final class FixedEmbeddings implements EmbeddingGateway {

        private final Map<String, List<Float>> vectors = new HashMap<>();
        private final List<EmbeddingRole> roles = new ArrayList<>();

        private void put(String text, List<Float> vector) {
            vectors.put(text, vector);
        }

        @Override
        public String model() {
            return "fixed";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            roles.add(role);
            return texts.stream()
                    .map(text -> vectors.getOrDefault(text, List.of(0f, 0f)))
                    .toList();
        }
    }

    private static final class BrokenEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "broken";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new IllegalStateException("임베딩이 죽었다");
        }
    }
}
