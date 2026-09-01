package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

import lombok.extern.slf4j.Slf4j;

/**
 * 변경·취소가 <b>어느 확정 일정</b>을 가리키는지 정한다.
 *
 * <p>가장 센 신호는 의미가 아니라 <b>시간과 출처</b>다. "회의"라는 제목은 사용자의 달력에 열 개가 있을
 * 수 있고, 그중 어느 것인지를 가르는 것은 입력에 적힌 날짜와 그 일정이 어디서 왔는지다. 임베딩은
 * "팀 미팅"과 "주간 회의"처럼 <b>같은 일정이 다르게 불린 경우</b>를 위한 항이고, 그 몫만 준다.
 *
 * <p><b>임베딩으로 답을 정하지 않는다.</b> 1위가 절대 점수에 못 미치거나 2위를 충분히 떼지 못하면
 * 비운다. 그 절대 점수는 조치마다 다르다 — 취소는 일정을 지우므로 변경보다 높게 잡는다. 그러면 제안은 {@code TARGET_AMBIGUOUS}로 인박스에 남아 사용자가 고르게 된다 — 코사인 하나가
 * 사용자의 회의를 조용히 지우게 두지 않는다.
 *
 * <p>판정할 수 없는 경우도 전부 비운다. 초안에 제목이나 시작 시각이 없을 때, 후보가 없을 때, 임베딩이
 * 죽었을 때가 여기에 해당한다. <b>선별 관문과 기울이는 방향이 반대인 것에 주의한다</b> — 그쪽은 막는
 * 쪽으로 기울면 일정이 사라지므로 통과가 안전하고, 이쪽은 아무거나 고르면 남의 일정이 바뀌므로 비우는
 * 것이 안전하다.
 */
@Slf4j
public class ResolveScheduleTarget {

    /** 제목 · 시각 · 출처의 몫. 셋을 더하면 1이고, 값은 실사용 분포를 보고 고칠 대상이라 설정으로 뺀다. */
    private static final double TITLE_WEIGHT = 0.5;

    private static final double TIME_WEIGHT = 0.3;
    private static final double ORIGIN_WEIGHT = 0.2;

    private final ScheduleTargetFinder candidates;
    private final EmbeddingGateway embeddings;
    private final Duration window;
    private final double minimumScore;
    /**
     * 취소만 따로 두는 이유는 <b>틀렸을 때 되돌릴 수 있는지</b>가 다르기 때문이다. 잘못 고른 변경은
     * 사용자가 달력에서 이상한 시각을 보고 고칠 수 있지만, 잘못 고른 취소는 그 일정을 지운다 —
     * 사라진 것은 눈에 띄지도 않는다. 못 넘으면 비고, 그러면 사용자가 인박스에서 고른다.
     */
    private final double cancelMinimumScore;

    private final double minimumMargin;
    /** 사용자에게 내미는 후보 수의 상한. 너무 많으면 고르는 일이 다시 어려워진다. */
    private final int maximumCandidates;

    public ResolveScheduleTarget(
            ScheduleTargetFinder candidates,
            EmbeddingGateway embeddings,
            Duration window,
            double minimumScore,
            double cancelMinimumScore,
            double minimumMargin,
            int maximumCandidates) {
        this.candidates = candidates;
        this.embeddings = embeddings;
        this.window = window;
        this.minimumScore = minimumScore;
        this.cancelMinimumScore = cancelMinimumScore;
        this.minimumMargin = minimumMargin;
        this.maximumCandidates = maximumCandidates;
    }

    /**
     * {@code draft}는 해석이 뽑아낸 대상 서술이다 — 변경이면 바뀐 뒤의 시각이고 취소면 그 일정 자신의
     * 시각이며, 제목은 양쪽 다 기존 일정을 가리킨다.
     *
     * <p>{@code targetStartAt}은 <b>그 일정이 지금 잡혀 있는 시각</b>이다. 입력이 말해 주지 않으면
     * 비어 있고, 그때는 초안의 시작 시각으로 대신한다 — 취소는 초안의 시각이 이미 그 일정 자신의
     * 것이라 그대로 맞고, 변경은 아쉬운 대로 새 시각 근처를 본다.
     *
     * <p><b>원문이 아니라 이 제목을 재는 것이 중요하다.</b> "아 그리고 내일 회의 4시로 미뤄졌대요
     * 다들 참고~"를 일정 제목과 재면 문장의 나머지 낱말이 점수를 다 먹는다. 레지스터가 다르다.
     */
    public ScheduleTargetResolution resolve(
            UUID userId, ProposalType type, ScheduleDraft draft, OffsetDateTime targetStartAt, String sourcePlatform) {
        if (draft == null || draft.title() == null || draft.title().isBlank()) {
            return ScheduleTargetResolution.notFound();
        }
        // **찾는 기준은 바뀐 뒤가 아니라 바뀌기 전이다.** "내일 일정 다음주로 옮겨"에서 그 일정은
        // 내일 있지 다음 주에 있지 않다. 초안의 startAt은 변경에서 새 시각이라 그것으로 뒤지면
        // 일정이 없는 자리를 본다 — 창 안에 겨우 들어와도 시각 점수가 0이 되고, 출처가 없는 직접
        // 입력에서는 제목 만점(0.5)으로도 문턱(0.6)에 닿지 못한다.
        //
        // **없어야 하는 것은 앵커이지 초안의 시작 시각이 아니다.** 날짜만 말한 변경("내일 일정 9/13로
        // 옮겨")은 초안의 startAt이 비어 있고 targetStartAt만 찬다. 초안 쪽을 요구하면 그런 변경이
        // 언제나 대상을 못 찾아, 시각을 비워 둘 수 있게 연 것이 그대로 무의미해진다.
        OffsetDateTime anchor = targetStartAt != null ? targetStartAt : draft.startAt();
        if (anchor == null) {
            return ScheduleTargetResolution.notFound();
        }
        List<ScheduleTargetCandidate> found =
                candidates.findCandidates(userId, anchor.minus(window), anchor.plus(window));
        if (found.isEmpty()) {
            return ScheduleTargetResolution.notFound();
        }

        List<Double> scores = score(draft, anchor, sourcePlatform, found);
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
        if (qualified.size() == 1) {
            return ScheduleTargetResolution.resolved(
                    qualified.getFirst().candidate().scheduleId());
        }

        // 1위가 2위를 충분히 뗐으면 사용자를 부르지 않는다. 못 뗐으면 고르는 일은 사람의 몫이다 —
        // 비슷한 점수 중에 하나를 집는 것은 동전 던지기이고, 틀리면 남의 일정이 바뀐다.
        double best = qualified.getFirst().score();
        double runnerUp = qualified.get(1).score();
        if (best - runnerUp >= minimumMargin) {
            return ScheduleTargetResolution.resolved(
                    qualified.getFirst().candidate().scheduleId());
        }
        return ScheduleTargetResolution.ambiguous(qualified.stream()
                .limit(maximumCandidates)
                .map(Scored::candidate)
                .toList());
    }

    private double minimumScoreFor(ProposalType type) {
        return type == ProposalType.CANCEL ? cancelMinimumScore : minimumScore;
    }

    private record Scored(ScheduleTargetCandidate candidate, double score) {}

    /** 벡터를 못 뜨면 빈 목록이다. 제목을 못 재는 채로 시각만으로 고르면 같은 날의 아무 일정이나 걸린다. */
    private List<Double> score(
            ScheduleDraft draft, OffsetDateTime anchor, String sourcePlatform, List<ScheduleTargetCandidate> found) {
        List<Float> titleVector;
        List<List<Float>> candidateVectors;
        try {
            titleVector = embeddings
                    .embedAll(List.of(draft.title()), EmbeddingRole.QUERY)
                    .getFirst();
            candidateVectors = embeddings.embedAll(
                    found.stream().map(ScheduleTargetCandidate::title).toList(), EmbeddingRole.PASSAGE);
        } catch (RuntimeException unavailable) {
            log.warn("schedule target matching skipped, embedding unavailable: {}", unavailable.toString());
            return List.of();
        }
        if (candidateVectors.size() != found.size()) {
            return List.of();
        }

        return java.util.stream.IntStream.range(0, found.size())
                .mapToObj(i -> TITLE_WEIGHT * titleSimilarity(titleVector, candidateVectors.get(i))
                        + TIME_WEIGHT * timeCloseness(anchor, found.get(i).startAt())
                        + ORIGIN_WEIGHT
                                * originMatch(sourcePlatform, found.get(i).originPlatform()))
                .toList();
    }

    /** 음수 유사도는 0으로 접는다. "반대 방향"과 "무관"을 구분해 봐야 가중합에서 뜻이 없다. */
    private static double titleSimilarity(List<Float> left, List<Float> right) {
        return Math.max(0, CosineSimilarity.between(left, right));
    }

    /** 창의 끝에서 0, 같은 시각에서 1로 곧게 떨어진다. */
    private double timeCloseness(OffsetDateTime anchor, OffsetDateTime candidateStartAt) {
        if (candidateStartAt == null) {
            return 0;
        }
        long apart = Math.abs(ChronoUnit.MINUTES.between(anchor, candidateStartAt));
        long span = Math.max(1, window.toMinutes());
        return Math.max(0, 1 - (double) apart / span);
    }

    /**
     * 같은 출처에서 온 일정인지. 손으로 만든 일정과 직접 입력에는 출처가 없어 0이다 — 벌점이 아니라
     * 가산점이 없는 것이고, 그때는 제목과 시각이 판정을 이끈다.
     */
    private static double originMatch(String sourcePlatform, String candidatePlatform) {
        return sourcePlatform != null && sourcePlatform.equalsIgnoreCase(candidatePlatform) ? 1 : 0;
    }
}
