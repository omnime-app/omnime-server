package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy;

import lombok.extern.slf4j.Slf4j;

/**
 * 변경·취소가 <b>어느 확정 일정</b>을 가리키는지 정한다.
 *
 * <p><b>이 판정에 들어오는 것은 {@link ScheduleReference} 하나뿐이다.</b> 바뀐 뒤의 값은 이 함수가
 * 볼 수 없고, 그래서 <b>목적지를 뒤지는 일이 일어날 수 없다.</b> 예전에는 대상 시각이 비면 초안의
 * 시작 시각 — 즉 옮겨 갈 곳 — 으로 대신했고, "내일 일정 다음주로 옮겨"가 다음 주를 뒤졌다.
 * 제안은 "못 찾았다"는데 기록에는 목적지 날짜가 찍혀 두 화면이 다른 말을 했다.
 *
 * <p>좁히는 순서는 <b>싼 것부터</b>다. 조건으로 거르는 일은 인덱스가 하고, 의미로 재는 일은 그 결과에
 * 대해서만 한다. 임베딩 비용은 후보 수에 비례하므로 조회 상한이 그 비용의 상한이다.
 *
 * <p><b>검색어가 없으면 임베딩을 부르지 않는다.</b> "내일 일정 전부 미뤄줘"에는 잴 질의가 없다 —
 * 조건을 통과한 것이 곧 대상이다. 분기 기준이 {@link ReferenceScope}가 아니라 검색어의 유무인 것에
 * 주의한다. {@code ALL}에도 검색어가 있을 수 있고("내일 <b>회의</b> 전부 취소"), 그때는 임베딩이
 * 그 안에서 다시 좁힌다.
 *
 * <p><b>임베딩으로 답을 정하지 않는다.</b> 1위가 절대 점수에 못 미치거나 2위를 충분히 떼지 못하면
 * 비운다. 그 절대 점수는 조치마다 다르다 — 취소는 일정을 지우므로 변경보다 높게 잡는다. 문턱을 넘은
 * 것이 여럿인데 1위가 떼지 못했으면 제안은 {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고르고,
 * 문턱을 넘은 것이 하나도 없으면 {@code TARGET_NOT_FOUND}다 — 코사인 하나가 사용자의 회의를 조용히
 * 지우게 두지 않는다.
 *
 * <p>판정할 수 없는 경우도 전부 비운다. 조건이 대상을 가리키지 못할 때, 후보가 없을 때, 임베딩이
 * 죽었을 때가 여기에 해당한다. <b>선별 관문과 기울이는 방향이 반대인 것에 주의한다</b> — 그쪽은 막는
 * 쪽으로 기울면 일정이 사라지므로 통과가 안전하고, 이쪽은 아무거나 고르면 남의 일정이 바뀌므로 비우는
 * 것이 안전하다.
 *
 * <p><b>비울 때는 까닭을 함께 적는다</b>({@link TargetNotFoundReason}). 정말 없는 것, 문턱 아래에만 있는 것,
 * 하위 작업을 넣을 수 없는 종류인 것, 고장 난 것은 사용자가 할 일이 다르다. 문턱 아래에서 가장 가까웠던
 * 몇 건은 "비슷한 일정"으로 싣는다 — 대상으로 정하지는 않고, 고르는 것은 여전히 사람이다.
 */
@Slf4j
public class ResolveScheduleTarget {

    /**
     * 질의 · 시각 · 출처의 몫. <b>범위를 말했는지에 따라 갈린다.</b>
     *
     * <p>범위를 말했으면 "그 안에 있다"는 것은 이미 조건으로 걸러진 사실이라, 거기서 다시 시각으로
     * 점수를 매기면 같은 신호를 두 번 세는 것이다. 그때는 시각 항을 빼고 그 몫을 질의에 얹는다.
     * 범위를 말하지 않았으면 시각은 조건이 아니므로 점수로 남는다 — 명령을 내린 시각에 가까운 일정이
     * 대개 맞다.
     */
    private static final double QUERY_WEIGHT_WITH_RANGE = 0.75;

    private static final double ORIGIN_WEIGHT_WITH_RANGE = 0.25;
    private static final double QUERY_WEIGHT_WITHOUT_RANGE = 0.6;
    private static final double TIME_WEIGHT_WITHOUT_RANGE = 0.2;
    private static final double ORIGIN_WEIGHT_WITHOUT_RANGE = 0.2;

    /**
     * <b>앱 안에서 넣은 요청</b>의 몫. 출처 항이 늘 0이라(앱 안 입력끼리는 맞대 볼 표시가 없다) 위 몫을 그대로 쓰면
     * 점수 상한이 0.75에 묶여, 날짜를 말한 취소는 유사도 0.93을 넘어야 문턱(0.7)에 닿았다 — 앱으로 친 취소 대부분이
     * "못 찾음"이었다. 출처 몫을 빼고 나머지를 1로 다시 나눈다. 저울은 <b>요청 기준</b>이라 한 요청 안의 모든 후보가
     * 같은 몫으로 재진다(후보마다 빼면 메신저에서 온 정답 일정만 깎인다 — 벤치마크 2026-09-24의 M1 대 M1req).
     *
     * <p>범위를 말하지 않았으면 시각을 0.05만 남긴다. 유사도는 후보끼리 0.05 안팎으로만 벌어지는데 시각은 0~1로
     * 벌어져, 시각 몫이 크면 가까운 날의 엉뚱한 일정이 이름 맞는 일정을 이겼다.
     *
     * <p>메신저·공유하기로 들어온 요청은 그대로다 — 출처가 실제로 말해 주는 것이 있다.
     */
    private static final double QUERY_WEIGHT_IN_APP_WITH_RANGE = 1.0;

    private static final double QUERY_WEIGHT_IN_APP_WITHOUT_RANGE = 0.95;
    private static final double TIME_WEIGHT_IN_APP_WITHOUT_RANGE = 0.05;

    private final ScheduleTargetFinder candidates;
    private final EmbeddingGateway embeddings;
    /** 시각 근접이 0으로 떨어지는 폭. 범위를 말하지 않은 요청에서만 쓴다. */
    private final Duration proximityWindow;

    private final double minimumScore;
    /**
     * 취소만 따로 두는 이유는 <b>틀렸을 때 되돌릴 수 있는지</b>가 다르기 때문이다. 잘못 고른 변경은
     * 사용자가 달력에서 이상한 시각을 보고 고칠 수 있지만, 잘못 고른 취소는 그 일정을 지운다 —
     * 사라진 것은 눈에 띄지도 않는다. 못 넘으면 비고, 그러면 사용자가 인박스에서 고른다.
     */
    private final double cancelMinimumScore;

    private final double minimumMargin;
    /** DB에서 꺼내 임베딩에 태울 후보 수의 상한. 임베딩 비용의 상한이기도 하다. */
    private final int fetchLimit;
    /**
     * 한 제안이 한꺼번에 가리킬 수 있는 대상 수의 상한. "전부" 취소가 넘으면 상한까지만 대상으로 삼고
     * 잘렸다고 표시한다({@link #resolvedUpToLimit}). "전부" 변경이 여럿에 걸리면 애초에 고르게 한다.
     */
    private final int maximumTargets;
    /** 사용자에게 내미는 후보 수의 상한. 너무 많으면 고르는 일이 다시 어려워진다. */
    private final int maximumCandidates;
    /**
     * 비슷한 일정으로 싣는 점수의 하한. 문턱 아래라도 이만큼은 닮아야 "이 중에 있나요"라고 물을 수 있다 —
     * 이보다 낮은 것을 내밀면 "회의" 자리에 "치과 예약"이 뜬다.
     */
    private final double weakCandidateFloor;
    /** 비슷한 일정으로 싣는 수. 고르는 시트의 맨 위에 놓이므로 몇 건이면 된다. */
    private final int weakCandidateCount;
    /**
     * 말한 기간 안에 아무것도 없을 때 앞뒤로 넓혀 한 번 더 보는 날 수. "내일 발표 준비"인데 실제로는 모레인 경우를
     * 건진다. 넓혀서 찾은 것은 대상으로 정하지 않는다 — 사용자가 말한 날이 아니다.
     */
    private final int widenDays;
    /**
     * 날짜를 말하지 않은 요청에서 끝난 일정과 해낸 할 일에서 빼는 점수. "회의 취소"가 지난주 회의에 걸리지 않게
     * 앞으로 올 일정을 앞세운다. 날짜를 말했으면 그 날이 답이라 빼지 않는다.
     */
    private final double pastPenalty;
    /** 못 찾았을 때 공휴일·가져온 일정 이름과 맞대 볼 목록. */
    private final BlockedTargetLookup blockedTargets;
    /**
     * <b>서버가 대상을 정해도 되는 점수의 하한.</b> 문턱(변경 0.6·취소 0.7)을 넘고 2위를 떼었어도 1위가 이보다 낮으면
     * 정하지 않고 고르게 한다. 후보가 하나뿐일 때도 같다 — 그때는 뗄 2위가 없어 문턱만 넘으면 곧장 정해졌고,
     * 정말 없는 일정을 말했는데 기간 안의 유일한 일정이 지워졌다(벤치마크의 "엉뚱하게 확정" 네 건 전부).
     */
    private final double confirmFloor;
    /**
     * 날짜 없이 이름만 말한 요청에서 저장된 의미 벡터를 견줘 볼 일정 수. 가리킨 날(대개 지금)에 가까운 순이다. 벡터는
     * 잠겨 있어 DB가 견주지 못하고 서버가 풀어서 잰다 — 이 값이 그 일의 상한이다.
     */
    private final int meaningScanLimit;
    /**
     * 의미 벡터로 더 모으는 후보 수. 가까운 {@code fetchLimit}건과 합쳐 점수를 매기므로 둘의 합이 한 요청의 임베딩
     * 비용 상한이다. 0이면 더 모으지 않는다.
     */
    private final int meaningLimit;
    /** "그거·방금 만든 일정"이 가리킬 최근 기록. */
    private final RecentScheduleLookup recentSchedules;
    /** AI 제안이 만들거나 바꾼 일정을 "방금"으로 보는 폭(Q5: 30분). */
    private final Duration recentAiWindow;
    /** 손으로 만들거나 고친 일정을 "최근"으로 보는 폭(Q5: 하루). */
    private final Duration recentEditWindow;
    /**
     * <b>검색어와 이만큼은 닮아야 후보가 된다</b> — 점수와 따로 보는 유사도 하한(2026-10-17). 지금 임베딩 모델은 관련 없는 일정끼리도
     * 유사도가 0.77~0.83이라 점수 문턱(0.6)이 아무것도 거르지 못해, "모레 회의 취소"에 그날의 치과·스터디 카페가 고를 후보로 떴다. 이
     * 아래인 일정은 대상·고를 후보·비슷한 일정 어디에도 올리지 않는다. 말한 기간 안에 넘는 것이 없으면 기간 밖에서 이름이 닮은 일정을
     * 찾아 비슷한 일정으로만 내민다({@link #elsewhere}). 0이면 거르지 않는다.
     */
    private final double relevanceFloor;

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates) {
        this(
                candidates,
                embeddings,
                proximityWindow,
                minimumScore,
                cancelMinimumScore,
                minimumMargin,
                fetchLimit,
                maximumTargets,
                maximumCandidates,
                DEFAULT_WEAK_CANDIDATE_FLOOR,
                DEFAULT_WEAK_CANDIDATE_COUNT);
    }

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates,
            double weakCandidateFloor,
            int weakCandidateCount) {
        this(
                candidates,
                embeddings,
                proximityWindow,
                minimumScore,
                cancelMinimumScore,
                minimumMargin,
                fetchLimit,
                maximumTargets,
                maximumCandidates,
                weakCandidateFloor,
                weakCandidateCount,
                DEFAULT_WIDEN_DAYS,
                DEFAULT_PAST_PENALTY,
                BlockedTargetLookup.NONE,
                DEFAULT_CONFIRM_FLOOR);
    }

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates,
            double weakCandidateFloor,
            int weakCandidateCount,
            int widenDays,
            double pastPenalty,
            BlockedTargetLookup blockedTargets,
            double confirmFloor) {
        this(
                candidates,
                embeddings,
                proximityWindow,
                minimumScore,
                cancelMinimumScore,
                minimumMargin,
                fetchLimit,
                maximumTargets,
                maximumCandidates,
                weakCandidateFloor,
                weakCandidateCount,
                widenDays,
                pastPenalty,
                blockedTargets,
                confirmFloor,
                DEFAULT_MEANING_SCAN_LIMIT,
                DEFAULT_MEANING_LIMIT);
    }

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates,
            double weakCandidateFloor,
            int weakCandidateCount,
            int widenDays,
            double pastPenalty,
            BlockedTargetLookup blockedTargets,
            double confirmFloor,
            int meaningScanLimit,
            int meaningLimit) {
        this(
                candidates,
                embeddings,
                proximityWindow,
                minimumScore,
                cancelMinimumScore,
                minimumMargin,
                fetchLimit,
                maximumTargets,
                maximumCandidates,
                weakCandidateFloor,
                weakCandidateCount,
                widenDays,
                pastPenalty,
                blockedTargets,
                confirmFloor,
                meaningScanLimit,
                meaningLimit,
                RecentScheduleLookup.NONE,
                DEFAULT_RECENT_AI_WINDOW,
                DEFAULT_RECENT_EDIT_WINDOW);
    }

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates,
            double weakCandidateFloor,
            int weakCandidateCount,
            int widenDays,
            double pastPenalty,
            BlockedTargetLookup blockedTargets,
            double confirmFloor,
            int meaningScanLimit,
            int meaningLimit,
            RecentScheduleLookup recentSchedules,
            Duration recentAiWindow,
            Duration recentEditWindow) {
        this(
                candidates,
                embeddings,
                proximityWindow,
                minimumScore,
                cancelMinimumScore,
                minimumMargin,
                fetchLimit,
                maximumTargets,
                maximumCandidates,
                weakCandidateFloor,
                weakCandidateCount,
                widenDays,
                pastPenalty,
                blockedTargets,
                confirmFloor,
                meaningScanLimit,
                meaningLimit,
                recentSchedules,
                recentAiWindow,
                recentEditWindow,
                DEFAULT_RELEVANCE_FLOOR);
    }

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration proximityWindow,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int fetchLimit,
            int maximumTargets,
            int maximumCandidates,
            double weakCandidateFloor,
            int weakCandidateCount,
            int widenDays,
            double pastPenalty,
            BlockedTargetLookup blockedTargets,
            double confirmFloor,
            int meaningScanLimit,
            int meaningLimit,
            RecentScheduleLookup recentSchedules,
            Duration recentAiWindow,
            Duration recentEditWindow,
            double relevanceFloor) {
        this.candidates = candidates;
        this.embeddings = embeddings;
        this.proximityWindow = proximityWindow;
        this.minimumScore = minimumScore;
        this.cancelMinimumScore = cancelMinimumScore;
        this.minimumMargin = minimumMargin;
        this.fetchLimit = fetchLimit;
        this.maximumTargets = maximumTargets;
        this.maximumCandidates = maximumCandidates;
        this.weakCandidateFloor = weakCandidateFloor;
        this.weakCandidateCount = weakCandidateCount;
        this.widenDays = widenDays;
        this.pastPenalty = pastPenalty;
        this.blockedTargets = blockedTargets == null ? BlockedTargetLookup.NONE : blockedTargets;
        this.confirmFloor = confirmFloor;
        this.meaningScanLimit = meaningScanLimit;
        this.meaningLimit = meaningLimit;
        this.recentSchedules = recentSchedules == null ? RecentScheduleLookup.NONE : recentSchedules;
        this.recentAiWindow = recentAiWindow;
        this.recentEditWindow = recentEditWindow;
        this.relevanceFloor = relevanceFloor;
    }

    /** 설정을 넘기지 않는 호출(시험)의 기본값. 운영 값은 {@code target-matching}에 있다. */
    private static final double DEFAULT_WEAK_CANDIDATE_FLOOR = 0.35;

    private static final int DEFAULT_WEAK_CANDIDATE_COUNT = 3;

    private static final int DEFAULT_WIDEN_DAYS = 3;

    private static final double DEFAULT_PAST_PENALTY = 0.1;

    private static final double DEFAULT_CONFIRM_FLOOR = 0.88;

    private static final int DEFAULT_MEANING_SCAN_LIMIT = 5000;

    private static final int DEFAULT_MEANING_LIMIT = 20;

    /** 설정을 넘기지 않는 호출(시험)은 거르지 않는다 — 지금까지의 시험이 재던 그대로다. */
    private static final double DEFAULT_RELEVANCE_FLOOR = 0;

    private static final Duration DEFAULT_RECENT_AI_WINDOW = Duration.ofMinutes(30);

    private static final Duration DEFAULT_RECENT_EDIT_WINDOW = Duration.ofDays(1);

    /** 기간을 말하지 않은 요청에서 공휴일·가져온 일정을 맞대 볼 폭. 지난 것보다 올 것을 넓게 본다. */
    private static final int BLOCKED_LOOKBACK_DAYS = 30;

    private static final int BLOCKED_LOOKAHEAD_DAYS = 90;

    /**
     * {@code reference}는 해석이 뽑아낸 <b>바뀌기 전</b>의 조건이다. 바뀐 뒤의 값은 이 함수에 들어오지
     * 않는다.
     *
     * <p><b>원문이 아니라 검색어를 재는 것이 중요하다.</b> "아 그리고 내일 회의 4시로 미뤄졌대요
     * 다들 참고~"를 일정 제목과 재면 문장의 나머지 낱말이 점수를 다 먹는다. 레지스터가 다르다.
     */
    public ScheduleTargetResolution resolve(
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin) {
        return resolve(userId, type, reference, now, origin, Set.of());
    }

    /**
     * 사용자가 {@code #}으로 고른 일정({@code reference}는 그 일정에 못 박혀 있다). <b>다른 일정을 찾아 대신하지 않는다</b> — 사용자가
     * 정한 대상이다.
     *
     * <ul>
     *   <li>볼 수 있지만 이 조치로 바꿀 수 없으면 그 까닭을 막힌 일정으로 싣는다({@link ScheduleTargetFinder#refusalOf}) — "‘한강 러닝’
     *       일정은 만든 사람만 수정할 수 있어요"
     *   <li>바꿀 수 있으면 정해 둔 대상 그대로({@code NOT_A_TODO}도 그대로 — 종류를 바꾸면 담을 수 있다)
     *   <li>그 밖에는(지웠음·이제 볼 수 없음) {@link TargetNotFoundReason#PICKED_GONE}
     * </ul>
     */
    public ScheduleTargetResolution resolvePicked(
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin) {
        Optional<BlockedMatch> refused = candidates.refusalOf(userId, reference.scheduleId(), type);
        if (refused.isPresent()) {
            return ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of())
                    .withBlockedMatch(refused.get());
        }
        ScheduleTargetResolution found = resolve(userId, type, reference, now, origin);
        if (found.isResolved() || found.notFoundReason() == TargetNotFoundReason.NOT_A_TODO) {
            return found;
        }
        return ScheduleTargetResolution.notFound(TargetNotFoundReason.PICKED_GONE, List.of());
    }

    /**
     * {@code excluded}를 <b>없는 것으로 치고</b> 찾는다. "전부" 취소의 남은 묶음을 이어서 꺼낼 때 쓴다 — 이미 처리했거나
     * 다른 제안이 가리키고 있는 일정을 빼야 다음 묶음이 된다. 뺄 것만큼 더 읽어 상한이 빠진 자리로 줄지 않게 한다.
     */
    public ScheduleTargetResolution resolve(
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin,
            Set<UUID> excluded) {
        ScheduleTargetFinder finder = excluded.isEmpty() ? candidates : excluding(candidates, excluded);
        if (type == ProposalType.CANCEL) {
            finder = ownedOnly(finder);
        }
        ScheduleTargetResolution found = find(finder, userId, type, reference, now, origin);
        return blockedAmong(userId, reference, now, found);
    }

    /**
     * 함께하는 일정({@link ScheduleTargetCandidate#shared})을 없는 것으로 치고 찾는다. 취소가 쓴다 — 편집자도 함께하는 일정을 고칠
     * 수는 있지만 지우기는 소유자만이라, 후보로 내밀면 넣을 수 없는 제안이 된다. 의미 벡터는 id뿐이라 그대로 두고, 그 id를
     * 후보로 읽을 때 거른다.
     */
    private static ScheduleTargetFinder ownedOnly(ScheduleTargetFinder finder) {
        return new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return owned(finder.findCandidates(userId, reference, limit));
            }

            @Override
            public List<ScheduleTargetCandidate> findTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return owned(finder.findTodoCandidates(userId, reference, limit));
            }

            @Override
            public List<ScheduleTargetCandidate> findNonTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return owned(finder.findNonTodoCandidates(userId, reference, limit));
            }

            @Override
            public List<ScheduleMeaningVector> findMeaningVectors(
                    UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
                return finder.findMeaningVectors(userId, reference, todosOnly, limit);
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                return owned(finder.findCandidatesByIds(userId, reference, scheduleIds));
            }

            @Override
            public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
                return finder.findWritable(userId, reference)
                        .filter(target -> !target.candidate().shared());
            }

            @Override
            public Optional<ScheduleTargetCandidate.PointedOccurrence> occurrenceOf(
                    UUID userId, UUID scheduleId, java.time.LocalDate date) {
                return finder.occurrenceOf(userId, scheduleId, date);
            }

            private List<ScheduleTargetCandidate> owned(List<ScheduleTargetCandidate> found) {
                return found.stream().filter(candidate -> !candidate.shared()).toList();
            }
        };
    }

    private static ScheduleTargetFinder excluding(ScheduleTargetFinder finder, Set<UUID> excluded) {
        return new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return without(finder.findCandidates(userId, reference, limit + excluded.size()), limit);
            }

            @Override
            public List<ScheduleTargetCandidate> findTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return without(finder.findTodoCandidates(userId, reference, limit + excluded.size()), limit);
            }

            @Override
            public List<ScheduleTargetCandidate> findNonTodoCandidates(
                    UUID userId, ScheduleReference reference, int limit) {
                return without(finder.findNonTodoCandidates(userId, reference, limit + excluded.size()), limit);
            }

            @Override
            public List<ScheduleMeaningVector> findMeaningVectors(
                    UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
                return finder.findMeaningVectors(userId, reference, todosOnly, limit).stream()
                        .filter(vector -> !excluded.contains(vector.scheduleId()))
                        .toList();
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                return finder.findCandidatesByIds(
                        userId,
                        reference,
                        scheduleIds.stream()
                                .filter(id -> !excluded.contains(id))
                                .toList());
            }

            @Override
            public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
                return finder.findWritable(userId, reference)
                        .filter(target -> !excluded.contains(target.candidate().scheduleId()));
            }

            @Override
            public Optional<ScheduleTargetCandidate.PointedOccurrence> occurrenceOf(
                    UUID userId, UUID scheduleId, java.time.LocalDate date) {
                return finder.occurrenceOf(userId, scheduleId, date);
            }

            private List<ScheduleTargetCandidate> without(List<ScheduleTargetCandidate> found, int limit) {
                return found.stream()
                        .filter(candidate -> !excluded.contains(candidate.scheduleId()))
                        .limit(limit)
                        .toList();
            }
        };
    }

    /**
     * "없다"로 끝났는데 검색어가 공휴일이나 가져온 일정의 이름이면 그것을 싣는다. 사용자는 달력에서 그 일정을 보고
     * 있어 "없어요"는 거짓말처럼 들린다 — 바꿀 수 없는 일정이라서 후보가 아니었다고 말한다.
     *
     * <p>비슷한 일정이 있어도(NO_CLOSE_MATCH) 싣는다. 고를 것은 그대로 두고 한 줄을 더할 뿐이다. 대상을 정했거나
     * 고를 후보가 있으면 보지 않는다.
     */
    private ScheduleTargetResolution blockedAmong(
            UUID userId, ScheduleReference reference, OffsetDateTime now, ScheduleTargetResolution found) {
        TargetNotFoundReason reason = found.notFoundReason();
        if ((reason != TargetNotFoundReason.NOTHING_THERE && reason != TargetNotFoundReason.NO_CLOSE_MATCH)
                || reference.query() == null) {
            return found;
        }
        OffsetDateTime from = reference.from() != null
                ? reference.from()
                : (reference.to() != null ? reference.to() : now).minusDays(BLOCKED_LOOKBACK_DAYS);
        OffsetDateTime to = reference.to() != null
                ? reference.to()
                : (reference.from() != null ? reference.from() : now).plusDays(BLOCKED_LOOKAHEAD_DAYS);
        List<BlockedMatch> nearby;
        try {
            nearby = blockedTargets.within(userId, from, to);
        } catch (RuntimeException unavailable) {
            // 덧붙이는 한 줄이다. 못 읽었다고 찾기 결과까지 버리지 않는다.
            log.warn("blocked target lookup skipped: {}", unavailable.toString());
            return found;
        }
        return nearby.stream()
                .filter(match -> match.isNamedBy(reference.query()))
                .findFirst()
                .map(found::withBlockedMatch)
                .orElse(found);
    }

    private ScheduleTargetResolution find(
            ScheduleTargetFinder finder,
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin) {
        if (reference == null || !reference.describesTarget()) {
            return ScheduleTargetResolution.notFound();
        }
        if (reference.isFixed()) {
            return fixed(finder, userId, type, reference);
        }
        if (reference.pointsAtRecent()) {
            return recent(finder, userId, type, reference, now, origin);
        }
        // 하위 작업은 할 일 성격의 일정에만 담는다. **꽉 찬 일정은 빼지 않는다** — 빼면 사용자가 말한 일정
        // 대신 옆 일정이 하나 남은 후보로 확정돼 엉뚱한 곳에 들어간다. 꽉 찬 것은 찾은 뒤에 알린다.
        boolean steps = type != null && type.touchesSteps();
        List<ScheduleTargetCandidate> found = steps
                ? finder.findTodoCandidates(userId, reference, fetchLimit)
                : finder.findCandidates(userId, reference, fetchLimit);
        // 하위 작업은 할 일이 아닌 일정까지 봐야 "그 기간에 아무것도 없다"고 말할 수 있다. 한 번만 읽는다.
        List<ScheduleTargetCandidate> others =
                steps && found.isEmpty() ? finder.findNonTodoCandidates(userId, reference, fetchLimit) : null;
        if (found.isEmpty() && reference.hasRange() && (others == null || others.isEmpty())) {
            return widened(finder, userId, steps, reference, now, origin);
        }
        if (reference.query() == null) {
            return withoutQuery(finder, userId, type, reference, found, others);
        }

        Scoring scoring = new Scoring(reference, now, origin);
        if (!reference.hasRange()) {
            // 날짜를 말하지 않았으면 가까운 것만으로는 먼 일정을 못 찾는다. 이름이 닮은 것을 더 모아 함께 잰다.
            found = withMeaningRecall(finder, userId, reference, steps, found, scoring);
        }
        Optional<List<Scored>> scores = scoring.score(found);
        if (scores.isEmpty()) {
            return ScheduleTargetResolution.notFound(TargetNotFoundReason.LOOKUP_FAILED, List.of());
        }

        // 문턱을 넘은 것만 후보다. 못 넘은 것을 목록에 올리면 "회의 변경" 제안의 후보로 "치과 예약"이 뜬다. 검색어와 닮지 않은
        // 것은 점수와 무관하게 뺀다(relevanceFloor).
        double threshold = minimumScoreFor(type);
        List<Scored> qualified = ranked(relevant(scores.get()), threshold);
        if (!qualified.isEmpty()) {
            return decide(type, reference, qualified);
        }
        log.debug("schedule target not found: {} candidates, none above {}", found.size(), threshold);

        List<Scored> near = new ArrayList<>(scores.get());
        if (steps) {
            // 할 일 중에는 없었다. 사용자가 말한 일정이 다른 종류로 있으면 "할 일이 아니라서"가 답이다 — 그
            // 사실을 모르면 사용자는 설명을 몇 번 고쳐도 같은 자리로 돌아온다.
            List<ScheduleTargetCandidate> notTodoFound =
                    others != null ? others : finder.findNonTodoCandidates(userId, reference, fetchLimit);
            Optional<List<Scored>> otherScores = scoring.score(notTodoFound);
            if (otherScores.isEmpty()) {
                return ScheduleTargetResolution.notFound(TargetNotFoundReason.LOOKUP_FAILED, List.of());
            }
            List<Scored> notTodos = ranked(relevant(otherScores.get()), threshold);
            if (!notTodos.isEmpty()) {
                return ScheduleTargetResolution.notFound(
                        TargetNotFoundReason.NOT_A_TODO, candidatesOf(notTodos, weakCandidateCount));
            }
            near.addAll(otherScores.get());
        }
        List<Scored> close = ranked(relevant(near), weakCandidateFloor);
        if (!close.isEmpty()) {
            return ScheduleTargetResolution.notFound(
                    TargetNotFoundReason.NO_CLOSE_MATCH, candidatesOf(close, weakCandidateCount));
        }
        if (reference.hasRange()) {
            List<ScheduleTargetCandidate> elsewhere = elsewhere(finder, userId, steps, reference, scoring);
            if (!elsewhere.isEmpty()) {
                return ScheduleTargetResolution.foundNearby(elsewhere);
            }
        }
        return ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of());
    }

    /**
     * 말한 기간 안에 검색어와 닮은 일정이 없었다 — 말한 날이 틀렸을 수 있다(모델이 날짜를 말하지 않은 문장에 오늘을 지어내기도 한다,
     * 8단계 측정 M5). 날짜와 무관하게 이름이 닮은 일정을 찾아 <b>비슷한 일정으로만</b> 돌려준다. 정하지 않는다 — 사용자가 말한 날이
     * 아니다. 거르는 하한이 없으면(0) 지금까지처럼 찾지 않는다.
     */
    private List<ScheduleTargetCandidate> elsewhere(
            ScheduleTargetFinder finder, UUID userId, boolean steps, ScheduleReference reference, Scoring scoring) {
        if (relevanceFloor <= 0) {
            return List.of();
        }
        List<ScheduleTargetCandidate> recalled =
                withMeaningRecall(finder, userId, reference, steps, List.of(), scoring);
        Optional<List<Scored>> scores = scoring.score(recalled);
        return scores.isEmpty()
                ? List.of()
                : candidatesOf(ranked(relevant(scores.get()), weakCandidateFloor), weakCandidateCount);
    }

    /** 검색어와 하한 이상 닮은 것. 하한이 0이면 모두다. */
    private List<Scored> relevant(List<Scored> scores) {
        return scores.stream()
                .filter(scored -> scored.similarity() >= relevanceFloor)
                .toList();
    }

    /**
     * 서버가 정해 둔 대상 — 사용자가 일정을 열어 놓고 부른 분석처럼 가리킬 일정이 이미 정해져 있다. <b>찾지 않고</b> 그 일정을
     * 이 사람이 고칠 수 있는지만 본다. 점수도 문턱도 없다 — 사람이 고른 것이다.
     *
     * <ul>
     *   <li>고칠 수 없으면(없음·지움·보기만·가져온 일정) {@code NOTHING_THERE}. 가르지 않는다 — 남의 일정이 있는지를 알려 주게 된다
     *   <li>하위 작업인데 할 일 종류가 아니면 {@code NOT_A_TODO}이고 그 일정을 비슷한 일정으로 싣는다 — 사용자가 종류를 바꾼 뒤
     *       고르게 하는 평소 흐름과 같다
     * </ul>
     */
    private static ScheduleTargetResolution fixed(
            ScheduleTargetFinder finder, UUID userId, ProposalType type, ScheduleReference reference) {
        Optional<ScheduleTargetFinder.WritableTarget> found = finder.findWritable(userId, reference);
        if (found.isEmpty()) {
            return ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of());
        }
        if (type != null && type.touchesSteps() && !found.get().todo()) {
            return ScheduleTargetResolution.notFound(
                    TargetNotFoundReason.NOT_A_TODO, List.of(found.get().candidate()));
        }
        return ScheduleTargetResolution.resolved(List.of(found.get().candidate()));
    }

    /**
     * "그거·방금 만든 일정" — 이름도 날짜도 없이 가리켰다(3-6). 조건으로 찾을 것이 없어 <b>최근 기록</b>에서 고른다.
     *
     * <ol>
     *   <li>AI 제안이 {@code recentAiWindow}(30분) 안에 만들거나 바꾼 일정 중 가장 최근 것. 메신저의 한 방에서 온
     *       요청이면 그 방의 것만이다.
     *   <li>없으면 {@code recentEditWindow}(하루) 안에 만들거나 고친 일정 중 가장 최근 것.
     *   <li>그것도 없으면 {@code NOTHING_THERE} — 가리킬 만한 것이 없다.
     * </ol>
     *
     * <p>고른 대상은 <b>언제나 확인을 받는다</b>(해석이 {@code pickedBy}를 보고 건다). 틀렸으면 사용자가 다른 일정을 고른다.
     * 후보가 여럿이어도 가장 최근 하나만 짚는다 — "그거"는 하나를 가리키는 말이다.
     */
    private ScheduleTargetResolution recent(
            ScheduleTargetFinder finder,
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin) {
        boolean steps = type != null && type.touchesSteps();
        OffsetDateTime aiSince = now.minus(recentAiWindow);
        Optional<ScheduleTargetCandidate> byAi =
                firstUsable(finder, userId, reference, recentSchedules.appliedByAiSince(userId, origin, aiSince));
        if (byAi.isPresent()) {
            return ScheduleTargetResolution.pickedRecently(
                    pointingAtTheChangedOccurrence(finder, userId, type, byAi.get(), aiSince),
                    TargetPickedBy.RECENT_AI,
                    steps);
        }
        OffsetDateTime editSince = now.minus(recentEditWindow);
        Optional<ScheduleTargetCandidate> edited =
                firstUsable(finder, userId, reference, recentSchedules.changedSince(userId, editSince));
        return edited.map(candidate -> ScheduleTargetResolution.pickedRecently(
                        pointingAtTheChangedOccurrence(finder, userId, type, candidate, editSince),
                        TargetPickedBy.RECENT_EDIT,
                        steps))
                .orElseGet(() -> ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of()));
    }

    /**
     * 짚은 대상이 반복 계열이고 그 창 안에 <b>이 회차만</b> 바꾼 회차가 있으면 그 회차를 가리킨다 — "방금 옮긴 그 회의 취소해"는
     * 다음 회차가 아니라 방금 옮긴 회차다. 변경 제안은 지운 회차를 가리키지 않는다(옮길 수 없다). 없으면 평소의 다음 회차다.
     */
    private ScheduleTargetCandidate pointingAtTheChangedOccurrence(
            ScheduleTargetFinder finder,
            UUID userId,
            ProposalType type,
            ScheduleTargetCandidate candidate,
            OffsetDateTime since) {
        if (!candidate.recurring() || type == null || type.touchesSteps()) {
            return candidate;
        }
        return recentSchedules
                .occurrenceChangedSince(userId, candidate.scheduleId(), since, type != ProposalType.UPDATE)
                .flatMap(date -> finder.occurrenceOf(userId, candidate.scheduleId(), date))
                .map(candidate::withOccurrence)
                .orElse(candidate);
    }

    /** 가장 최근 것부터 보며, 지금도 대상이 될 수 있는(살아 있고 가져온 것이 아닌) 첫 일정. */
    private static Optional<ScheduleTargetCandidate> firstUsable(
            ScheduleTargetFinder finder, UUID userId, ScheduleReference reference, List<UUID> newestFirst) {
        if (newestFirst.isEmpty()) {
            return Optional.empty();
        }
        return finder.findCandidatesByIds(userId, reference, newestFirst).stream()
                .findFirst();
    }

    /**
     * 말한 기간 안에 아무것도 없었다. <b>앞뒤로 넓혀 한 번 더 보되 대상으로 정하지 않는다</b> — 사용자가 말한 날이
     * 아니므로, 문턱을 넘었더라도 "비슷한 일정"으로만 내밀고 고르게 한다. 넓혀도 없으면 정말 없는 것이다.
     *
     * <p>하위 작업은 작업과 할 일 아닌 일정을 함께 본다. 넓혀서 찾은 것 중 할 일이 아닌 것은 고를 때 앱이 종류를
     * 바꾸게 한다 — 이미 있는 고르기 흐름과 같다.
     */
    private ScheduleTargetResolution widened(
            ScheduleTargetFinder finder,
            UUID userId,
            boolean steps,
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin) {
        ScheduleReference wide = reference.widened(widenDays);
        List<ScheduleTargetCandidate> near = new ArrayList<>(
                steps
                        ? finder.findTodoCandidates(userId, wide, fetchLimit)
                        : finder.findCandidates(userId, wide, fetchLimit));
        if (steps) {
            near.addAll(finder.findNonTodoCandidates(userId, wide, fetchLimit));
        }
        Scoring scoring = new Scoring(reference, now, origin);
        if (near.isEmpty() && reference.query() != null) {
            // 넓혀도 비었다. 말한 날이 틀렸을 수 있으니 이름이 닮은 일정을 날짜와 무관하게 찾아 "비슷한 일정"으로만
            // 내민다. 하위 작업도 종류를 가리지 않는다 — 넓혀서 찾은 것과 같은 고르기 흐름을 탄다.
            near.addAll(withMeaningRecall(finder, userId, reference, false, List.of(), scoring));
        }
        if (near.isEmpty()) {
            return ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of());
        }
        List<ScheduleTargetCandidate> close;
        if (reference.query() == null) {
            // 잴 말이 없으니 말한 날에 가까운 것부터다.
            OffsetDateTime anchor = reference.anchor(now);
            close = near.stream()
                    .sorted(Comparator.comparingLong(candidate -> candidate.startAt() == null
                            ? Long.MAX_VALUE
                            : Math.abs(ChronoUnit.MINUTES.between(anchor, candidate.startAt()))))
                    .limit(weakCandidateCount)
                    .toList();
        } else {
            Optional<List<Scored>> scores = scoring.score(near);
            if (scores.isEmpty()) {
                return ScheduleTargetResolution.notFound(TargetNotFoundReason.LOOKUP_FAILED, List.of());
            }
            close = candidatesOf(ranked(relevant(scores.get()), weakCandidateFloor), weakCandidateCount);
        }
        return close.isEmpty()
                ? ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of())
                : ScheduleTargetResolution.foundNearby(close);
    }

    /**
     * 가까운 후보에 <b>이름이 닮은 일정</b>을 더한다. 저장된 의미 벡터를 질의와 견줘 {@code meaningLimit}건을 고르고,
     * 이미 있는 것은 빼고 합친다. 합친 것 전부가 평소처럼 점수를 받는다 — 문턱·확정 하한·고르기는 그대로다.
     *
     * <p>더 모으지 못해도(벡터가 없거나 읽기가 실패해도) 가까운 후보만으로 계속한다. 덧붙이는 길이라 찾기를 막지 않는다.
     */
    private List<ScheduleTargetCandidate> withMeaningRecall(
            ScheduleTargetFinder finder,
            UUID userId,
            ScheduleReference reference,
            boolean todosOnly,
            List<ScheduleTargetCandidate> found,
            Scoring scoring) {
        if (meaningLimit <= 0 || reference.query() == null) {
            return found;
        }
        Set<UUID> seen = new HashSet<>();
        found.forEach(candidate -> seen.add(candidate.scheduleId()));
        List<ScheduleTargetCandidate> recalled;
        try {
            List<ScheduleMeaningVector> stored =
                    finder.findMeaningVectors(userId, reference, todosOnly, meaningScanLimit).stream()
                            .filter(vector -> vector.vector() != null && !seen.contains(vector.scheduleId()))
                            .toList();
            // 견줄 것이 없으면 질의도 뜨지 않는다.
            Optional<List<Float>> query = stored.isEmpty() ? Optional.empty() : scoring.queryVector();
            if (query.isEmpty()) {
                return found;
            }
            List<UUID> closest = stored.stream()
                    .map(vector ->
                            new Recalled(vector.scheduleId(), CosineSimilarity.between(query.get(), vector.vector())))
                    .sorted(Comparator.comparingDouble(Recalled::similarity).reversed())
                    .limit(meaningLimit)
                    .map(Recalled::scheduleId)
                    .toList();
            recalled = closest.isEmpty() ? List.of() : finder.findCandidatesByIds(userId, reference, closest);
        } catch (RuntimeException unavailable) {
            log.warn("schedule meaning recall skipped: {}", unavailable.toString());
            return found;
        }
        if (recalled.isEmpty()) {
            return found;
        }
        List<ScheduleTargetCandidate> merged = new ArrayList<>(found);
        recalled.stream().filter(candidate -> seen.add(candidate.scheduleId())).forEach(merged::add);
        return merged;
    }

    private record Recalled(UUID scheduleId, double similarity) {}

    /** 문턱을 넘은 것들 가운데서 대상을 정하거나 고를 후보를 내민다. */
    private ScheduleTargetResolution decide(ProposalType type, ScheduleReference reference, List<Scored> qualified) {
        List<ScheduleTargetCandidate> ranked =
                qualified.stream().map(Scored::candidate).toList();

        double best = qualified.getFirst().score();
        // 정하기에는 점수가 모자라다. 문턱은 넘었으니 고를 후보로는 내민다 — 후보가 하나여도 같다.
        boolean sureEnough = best >= confirmFloor;
        if (reference.scope() == ReferenceScope.ALL) {
            // "전부"는 걸린 것 전부가 답이라 하한을 보지 않는다(여러 건 취소는 어차피 묻는다). 걸린 것이 하나뿐이면
            // 하나를 정하는 것과 같아서 같은 하한을 건다.
            return ranked.size() == 1 && !sureEnough ? offer(ranked) : everythingMatching(type, ranked);
        }
        if (ranked.size() == 1) {
            return sureEnough ? ScheduleTargetResolution.resolved(List.of(ranked.getFirst())) : offer(ranked);
        }
        // 1위가 2위를 충분히 뗐으면 사용자를 부르지 않는다. 못 뗐으면 고르는 일은 사람의 몫이다 —
        // 비슷한 점수 중에 하나를 집는 것은 동전 던지기이고, 틀리면 남의 일정이 바뀐다.
        double runnerUp = qualified.get(1).score();
        if (best - runnerUp >= minimumMargin && sureEnough) {
            return ScheduleTargetResolution.resolved(List.of(ranked.getFirst()));
        }
        return offer(ranked);
    }

    /** {@code floor} 이상인 것을 점수가 높은 순으로. */
    private static List<Scored> ranked(List<Scored> scores, double floor) {
        return scores.stream()
                .filter(scored -> scored.score() >= floor)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .toList();
    }

    private static List<ScheduleTargetCandidate> candidatesOf(List<Scored> scored, int limit) {
        return scored.stream().limit(limit).map(Scored::candidate).toList();
    }

    /**
     * 검색어가 없는 요청. 잴 질의가 없으므로 <b>조건을 통과한 것이 곧 답</b>이고 점수를 매길 일이 없다.
     *
     * <p>{@link ReferenceScope#ONE}인데 검색어가 없는 경우도 여기로 온다 — "내일 일정 미뤄줘"처럼
     * 이름을 대지 않은 요청이다. 후보가 하나뿐이면 그것이 답이고, 여럿이면 사용자가 고른다. 조회하기
     * 전에 버리지 않는 이유가 이것이다.
     */
    private ScheduleTargetResolution withoutQuery(
            ScheduleTargetFinder finder,
            UUID userId,
            ProposalType type,
            ScheduleReference reference,
            List<ScheduleTargetCandidate> found,
            List<ScheduleTargetCandidate> notTodos) {
        if (found.isEmpty()) {
            // 잴 말이 없으니 걸린 것이 곧 답이다. 할 일 중에 없던 하위 작업이 다른 종류로 걸리면 그것이
            // "할 일이 아니라서"의 답이 된다.
            List<ScheduleTargetCandidate> others = notTodos != null
                    ? notTodos
                    : type != null && type.touchesSteps()
                            ? finder.findNonTodoCandidates(userId, reference, fetchLimit)
                            : List.of();
            return others.isEmpty()
                    ? ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of())
                    : ScheduleTargetResolution.notFound(
                            TargetNotFoundReason.NOT_A_TODO,
                            others.stream().limit(weakCandidateCount).toList());
        }
        if (reference.scope() == ReferenceScope.ALL) {
            return everythingMatching(type, found);
        }
        return found.size() == 1 ? ScheduleTargetResolution.resolved(List.of(found.getFirst())) : offer(found);
    }

    /**
     * "전부"에 걸린 것들. <b>변경이면 여럿일 때 고르게 한다.</b>
     *
     * <p>범위가 {@code ALL}이라는 것은 모델의 판정이다. "내일 일정 다음주로 옮겨줘"는 한국어에서
     * 전부인지 그중 하나인지 정말로 모호하고, 모델은 이것을 {@code ALL}로 읽는다 — 그러면 내일 있던
     * 세 건이 통째로 옮겨진다. 실제로 그렇게 동작했다.
     *
     * <p>여기서 대상을 확정해 버리면 사용자가 뒤늦게 좁힐 길이 없다.
     * {@code ScheduleProposal.targeting}은 서버가 이미 정한 대상에는 선택을 받지 않기 때문이다 —
     * 화면에서 할 수 있는 것이 "셋 다 하기"와 "안 하기"뿐이 된다. 후보로 내밀면 취소가 이미 쓰고 있는
     * 그 선택 화면이 그대로 열린다.
     *
     * <p><b>취소는 그대로 둔다.</b> "내일 일정 전부 취소"에서 열두 건 중 다섯을 고르라고 되묻는 것은
     * 사용자가 하지 않은 결정을 시키는 것이고, 그러면서 나머지 일곱은 여전히 남는다 — 그 판단은
     * {@link #resolvedUpToLimit}에 적힌 그대로 유효하다.
     */
    private ScheduleTargetResolution everythingMatching(ProposalType type, List<ScheduleTargetCandidate> targets) {
        // 하위 작업·코스도 변경처럼 고르게 한다. 여러 일정에 같은 줄을 한 번에 넣는 일은 드물고, 틀리면 여러 곳을
        // 되돌려야 한다.
        if ((type == ProposalType.UPDATE || type.touchesSteps() || type.touchesCourse()) && targets.size() > 1) {
            return offer(targets);
        }
        return resolvedUpToLimit(targets);
    }

    /**
     * "전부"를 상한까지만 처리한다. <b>생성과 같은 처리다</b> — 한 입력에서 일정이 여섯 개 나와도
     * 다섯 개까지만 제안이 되고 잘렸다고 표시된다. 여기서도 다섯 건을 처리하고 더 있었다고 말한다.
     *
     * <p>후보를 내밀어 고르게 하지 않는 이유는 <b>사용자가 이미 "전부"라고 말했기 때문이다.</b>
     * 열두 건 중 다섯을 고르라고 되묻는 것은 그가 하지 않은 결정을 시키는 것이고, 그러면서도
     * 나머지 일곱은 여전히 남는다.
     */
    private ScheduleTargetResolution resolvedUpToLimit(List<ScheduleTargetCandidate> targets) {
        return targets.size() <= maximumTargets
                ? ScheduleTargetResolution.resolved(targets)
                : ScheduleTargetResolution.resolvedUpToLimit(
                        targets.stream().limit(maximumTargets).toList(), targets.size() - maximumTargets);
    }

    /**
     * 고를 후보를 내민다. <b>잘라 냈으면 잘랐다고 말한다</b> — 그럴듯한 후보가 여덟인데 다섯만
     * 보여 주고 아무 말도 하지 않으면 사용자는 그 다섯이 전부인 줄 알고 그중에서 고른다.
     */
    private ScheduleTargetResolution offer(List<ScheduleTargetCandidate> ranked) {
        List<ScheduleTargetCandidate> shown =
                ranked.stream().limit(maximumCandidates).toList();
        return shown.size() < ranked.size()
                ? ScheduleTargetResolution.tooManyTargets(shown)
                : ScheduleTargetResolution.ambiguous(shown);
    }

    /** 사용자에게 내미는 후보 수의 상한. 코스 고치기가 곳으로 여정을 찾을 때도 같은 수까지 내민다. */
    int maximumCandidates() {
        return maximumCandidates;
    }

    private double minimumScoreFor(ProposalType type) {
        return type == ProposalType.CANCEL ? cancelMinimumScore : minimumScore;
    }

    /** {@code similarity}는 검색어와의 유사도만이다(관련 하한을 본다). {@code score}는 시각·출처를 더한 점수다. */
    private record Scored(ScheduleTargetCandidate candidate, double score, double similarity) {}

    /**
     * 한 요청의 점수 매기기. 할 일 중에서 한 번, 할 일 아닌 일정에서 한 번 더 잴 수 있어 <b>질의 벡터는 한 번만
     * 뜬다.</b>
     *
     * <p>벡터를 못 뜨면 비어 있다({@link Optional#empty()}). 질의를 못 재는 채로 시각만으로 고르면 같은 날의
     * 아무 일정이나 걸린다. 잴 후보가 없으면 임베딩을 부르지 않고 빈 목록이다.
     */
    private final class Scoring {

        private final ScheduleReference reference;
        private final OffsetDateTime now;
        private final InterpretationOrigin origin;
        private List<Float> queryVector;

        private Scoring(ScheduleReference reference, OffsetDateTime now, InterpretationOrigin origin) {
            this.reference = reference;
            this.now = now;
            this.origin = origin;
        }

        /** 질의 벡터. 한 요청에서 한 번만 뜬다. 못 뜨면 비어 있다. */
        private Optional<List<Float>> queryVector() {
            if (queryVector == null) {
                try {
                    queryVector = embeddings
                            .embedAll(List.of(reference.query()), EmbeddingRole.QUERY)
                            .getFirst();
                } catch (RuntimeException unavailable) {
                    log.warn("schedule target query embedding unavailable: {}", unavailable.toString());
                    return Optional.empty();
                }
            }
            return Optional.of(queryVector);
        }

        private Optional<List<Scored>> score(List<ScheduleTargetCandidate> found) {
            if (found.isEmpty()) {
                return Optional.of(List.of());
            }
            if (queryVector().isEmpty()) {
                return Optional.empty();
            }
            List<List<Float>> candidateVectors;
            try {
                candidateVectors = embeddings.embedAll(
                        found.stream()
                                .map(ScheduleTargetCandidate::matchableText)
                                .toList(),
                        EmbeddingRole.PASSAGE);
            } catch (RuntimeException unavailable) {
                log.warn("schedule target matching skipped, embedding unavailable: {}", unavailable.toString());
                return Optional.empty();
            }
            if (candidateVectors.size() != found.size()) {
                return Optional.empty();
            }

            boolean ranged = reference.hasRange();
            boolean inApp = OriginAffinity.isInsideTheApp(origin);
            double queryWeight;
            double timeWeight;
            double originWeight;
            if (inApp) {
                queryWeight = ranged ? QUERY_WEIGHT_IN_APP_WITH_RANGE : QUERY_WEIGHT_IN_APP_WITHOUT_RANGE;
                timeWeight = ranged ? 0 : TIME_WEIGHT_IN_APP_WITHOUT_RANGE;
                originWeight = 0;
            } else {
                queryWeight = ranged ? QUERY_WEIGHT_WITH_RANGE : QUERY_WEIGHT_WITHOUT_RANGE;
                timeWeight = ranged ? 0 : TIME_WEIGHT_WITHOUT_RANGE;
                originWeight = ranged ? ORIGIN_WEIGHT_WITH_RANGE : ORIGIN_WEIGHT_WITHOUT_RANGE;
            }
            OffsetDateTime anchor = reference.anchor(now);

            return Optional.of(IntStream.range(0, found.size())
                    .mapToObj(i -> {
                        double similarity = similarity(queryVector, candidateVectors.get(i));
                        return new Scored(
                                found.get(i),
                                queryWeight * similarity
                                        + timeWeight * timeCloseness(anchor, found.get(i))
                                        + originWeight
                                                * OriginAffinity.between(
                                                        origin, found.get(i).origin())
                                        - (ranged ? 0 : pastPenaltyOf(found.get(i))),
                                similarity);
                    })
                    .toList());
        }

        /**
         * 날짜를 말하지 않은 요청에서 <b>끝난 일정·해낸 할 일</b>이 빼는 몫. 둘 다여도 한 번만 뺀다 — 까닭이 둘이라도
         * "지금 가리킬 일정이 아닐 가능성"은 하나다.
         */
        private double pastPenaltyOf(ScheduleTargetCandidate candidate) {
            return candidate.finishedBefore(now) || candidate.completed() ? pastPenalty : 0;
        }
    }

    /** 음수 유사도는 0으로 접는다. "반대 방향"과 "무관"을 구분해 봐야 가중합에서 뜻이 없다. */
    private static double similarity(List<Float> left, List<Float> right) {
        return Math.max(0, CosineSimilarity.between(left, right));
    }

    /**
     * 창의 끝에서 0, 같은 시각에서 1로 곧게 떨어진다.
     *
     * <p><b>반복 계열은 언제나 1이다.</b> 그 {@code startAt}은 첫 회차라 3주 전에 시작한 매주 스터디를
     * 거리로 재면 0점이 되는데, 계열이 살아 있다면 그 날에도 회차가 있다.
     */
    private double timeCloseness(OffsetDateTime anchor, ScheduleTargetCandidate candidate) {
        if (candidate.recurring()) {
            return 1;
        }
        if (candidate.startAt() == null) {
            return 0;
        }
        long apart = Math.abs(ChronoUnit.MINUTES.between(anchor, candidate.startAt()));
        long span = Math.max(1, proximityWindow.toMinutes());
        return Math.max(0, 1 - (double) apart / span);
    }
}
