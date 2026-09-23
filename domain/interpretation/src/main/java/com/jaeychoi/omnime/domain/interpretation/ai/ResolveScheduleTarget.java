package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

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
 * 비운다. 그 절대 점수는 조치마다 다르다 — 취소는 일정을 지우므로 변경보다 높게 잡는다. 그러면
 * 제안은 {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고르게 된다 — 코사인 하나가 사용자의
 * 회의를 조용히 지우게 두지 않는다.
 *
 * <p>판정할 수 없는 경우도 전부 비운다. 조건이 대상을 가리키지 못할 때, 후보가 없을 때, 임베딩이
 * 죽었을 때가 여기에 해당한다. <b>선별 관문과 기울이는 방향이 반대인 것에 주의한다</b> — 그쪽은 막는
 * 쪽으로 기울면 일정이 사라지므로 통과가 안전하고, 이쪽은 아무거나 고르면 남의 일정이 바뀌므로 비우는
 * 것이 안전하다.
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
     * 한 제안이 한꺼번에 가리킬 수 있는 대상 수의 상한. 넘으면 확정하지 않고 사용자에게 되묻는다 —
     * "전부"라고 말한 사용자도 그것이 몇 건인지는 모르고 말한 것이다.
     */
    private final int maximumTargets;
    /** 사용자에게 내미는 후보 수의 상한. 너무 많으면 고르는 일이 다시 어려워진다. */
    private final int maximumCandidates;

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
        this.candidates = candidates;
        this.embeddings = embeddings;
        this.proximityWindow = proximityWindow;
        this.minimumScore = minimumScore;
        this.cancelMinimumScore = cancelMinimumScore;
        this.minimumMargin = minimumMargin;
        this.fetchLimit = fetchLimit;
        this.maximumTargets = maximumTargets;
        this.maximumCandidates = maximumCandidates;
    }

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
        if (reference == null || !reference.describesTarget()) {
            return ScheduleTargetResolution.notFound();
        }
        // 하위 작업은 작업 성격의 일정에만 담는다. **꽉 찬 일정은 빼지 않는다** — 빼면 사용자가 말한 일정
        // 대신 옆 일정이 하나 남은 후보로 확정돼 엉뚱한 곳에 들어간다. 꽉 찬 것은 찾은 뒤에 알린다.
        List<ScheduleTargetCandidate> found = type != null && type.touchesSteps()
                ? candidates.findTaskCandidates(userId, reference, fetchLimit)
                : candidates.findCandidates(userId, reference, fetchLimit);
        if (found.isEmpty()) {
            return ScheduleTargetResolution.notFound();
        }
        if (reference.query() == null) {
            return withoutQuery(type, reference, found);
        }

        List<Double> scores = score(reference, now, origin, found);
        if (scores.isEmpty()) {
            return ScheduleTargetResolution.notFound();
        }

        // 문턱을 넘은 것만 후보다. 못 넘은 것을 목록에 올리면 "회의 변경" 제안의 후보로 "치과 예약"이 뜬다.
        double threshold = minimumScoreFor(type);
        List<Scored> qualified = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            if (scores.get(i) >= threshold) {
                qualified.add(new Scored(found.get(i), scores.get(i)));
            }
        }
        if (qualified.isEmpty()) {
            log.debug("schedule target not found: {} candidates, none above {}", found.size(), threshold);
            return ScheduleTargetResolution.notFound();
        }
        qualified.sort(Comparator.comparingDouble(Scored::score).reversed());
        List<ScheduleTargetCandidate> ranked =
                qualified.stream().map(Scored::candidate).toList();

        if (reference.scope() == ReferenceScope.ALL) {
            return everythingMatching(type, ranked);
        }
        if (ranked.size() == 1) {
            return ScheduleTargetResolution.resolved(List.of(ranked.getFirst().scheduleId()));
        }
        // 1위가 2위를 충분히 뗐으면 사용자를 부르지 않는다. 못 뗐으면 고르는 일은 사람의 몫이다 —
        // 비슷한 점수 중에 하나를 집는 것은 동전 던지기이고, 틀리면 남의 일정이 바뀐다.
        double best = qualified.getFirst().score();
        double runnerUp = qualified.get(1).score();
        if (best - runnerUp >= minimumMargin) {
            return ScheduleTargetResolution.resolved(List.of(ranked.getFirst().scheduleId()));
        }
        return offer(ranked);
    }

    /**
     * 검색어가 없는 요청. 잴 질의가 없으므로 <b>조건을 통과한 것이 곧 답</b>이고 점수를 매길 일이 없다.
     *
     * <p>{@link ReferenceScope#ONE}인데 검색어가 없는 경우도 여기로 온다 — "내일 일정 미뤄줘"처럼
     * 이름을 대지 않은 요청이다. 후보가 하나뿐이면 그것이 답이고, 여럿이면 사용자가 고른다. 조회하기
     * 전에 버리지 않는 이유가 이것이다.
     */
    private ScheduleTargetResolution withoutQuery(
            ProposalType type, ScheduleReference reference, List<ScheduleTargetCandidate> found) {
        if (reference.scope() == ReferenceScope.ALL) {
            return everythingMatching(type, found);
        }
        return found.size() == 1
                ? ScheduleTargetResolution.resolved(List.of(found.getFirst().scheduleId()))
                : offer(found);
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
        // 하위 작업도 변경처럼 고르게 한다. 여러 일정에 같은 줄을 한 번에 넣는 일은 드물고, 틀리면 여러 곳을
        // 되돌려야 한다.
        if ((type == ProposalType.UPDATE || type.touchesSteps()) && targets.size() > 1) {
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
                ? ScheduleTargetResolution.resolved(idsOf(targets))
                : ScheduleTargetResolution.resolvedUpToLimit(
                        idsOf(targets.stream().limit(maximumTargets).toList()));
    }

    private static List<UUID> idsOf(List<ScheduleTargetCandidate> targets) {
        return targets.stream().map(ScheduleTargetCandidate::scheduleId).toList();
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

    private double minimumScoreFor(ProposalType type) {
        return type == ProposalType.CANCEL ? cancelMinimumScore : minimumScore;
    }

    private record Scored(ScheduleTargetCandidate candidate, double score) {}

    /** 벡터를 못 뜨면 빈 목록이다. 질의를 못 재는 채로 시각만으로 고르면 같은 날의 아무 일정이나 걸린다. */
    private List<Double> score(
            ScheduleReference reference,
            OffsetDateTime now,
            InterpretationOrigin origin,
            List<ScheduleTargetCandidate> found) {
        List<Float> queryVector;
        List<List<Float>> candidateVectors;
        try {
            queryVector = embeddings
                    .embedAll(List.of(reference.query()), EmbeddingRole.QUERY)
                    .getFirst();
            candidateVectors = embeddings.embedAll(
                    found.stream().map(ScheduleTargetCandidate::matchableText).toList(), EmbeddingRole.PASSAGE);
        } catch (RuntimeException unavailable) {
            log.warn("schedule target matching skipped, embedding unavailable: {}", unavailable.toString());
            return List.of();
        }
        if (candidateVectors.size() != found.size()) {
            return List.of();
        }

        boolean ranged = reference.hasRange();
        double queryWeight = ranged ? QUERY_WEIGHT_WITH_RANGE : QUERY_WEIGHT_WITHOUT_RANGE;
        double timeWeight = ranged ? 0 : TIME_WEIGHT_WITHOUT_RANGE;
        double originWeight = ranged ? ORIGIN_WEIGHT_WITH_RANGE : ORIGIN_WEIGHT_WITHOUT_RANGE;
        OffsetDateTime anchor = reference.anchor(now);

        return java.util.stream.IntStream.range(0, found.size())
                .mapToObj(i -> queryWeight * similarity(queryVector, candidateVectors.get(i))
                        + timeWeight * timeCloseness(anchor, found.get(i))
                        + originWeight
                                * OriginAffinity.between(origin, found.get(i).origin()))
                .toList();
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
