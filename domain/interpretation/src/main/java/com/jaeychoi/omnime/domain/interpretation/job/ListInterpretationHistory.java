package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * "내가 AI에게 무엇을 시켰나"의 기록. 요청 하나가 한 줄이고, 최신순이다.
 *
 * <p><b>두 종류의 요청을 다르게 취급한다.</b>
 *
 * <ul>
 *   <li><b>사용자가 직접 넣은 것</b>(텍스트·이미지)은 결과와 무관하게 전부 남긴다. 일정을 찾지 못한
 *       요청이야말로 사용자가 가장 궁금해하는 것이다 — 분명히 보냈는데 아무 일도 일어나지 않은 그
 *       요청이 기록에도 없으면, 앱이 삼킨 것인지 AI가 못 읽은 것인지 알 방법이 없다.
 *   <li><b>연동 메신저에서 자동으로 읽은 것</b>은 일정을 찾은 것({@code DONE})만 남긴다. 사용자가
 *       보낸 적 없는 잡담이 기록을 덮으면 기록이 쓸모를 잃는다.
 * </ul>
 *
 * <p>이 갈림이 앞으로 더 중요해진다. 임베딩으로 일정과 무관한 메시지를 걸러 AI에 넣지 않게 되면
 * 잡담은 애초에 잡이 되지 않으므로, 여기서 거르는 양은 줄어들되 규칙은 그대로 맞다.
 *
 * <p>제안은 잡이 가리키는 첫 건에서 <b>묶음 전체로 넓혀</b> 채운다. {@code interpretation_id}는 컬럼
 * 하나라 한 건만 가리키지만, 사진 한 장에서 다섯 건이 나온 요청에서 사용자가 본 것은 다섯 건이다.
 */
@RequiredArgsConstructor
public class ListInterpretationHistory {

    /**
     * 한 번에 돌려주는 최대 요청 수. 기록은 지우지 않고 쌓이기만 하므로 상한이 없으면 오래 쓴
     * 사용자의 첫 조회가 테이블 전체를 읽는다. 페이지네이션은 이 화면이 실제로 그만큼 길어질 때
     * 넣는다 — 지금 넣으면 쓰지 않는 커서 규약이 계약에 먼저 굳는다.
     */
    public static final int MAX_ENTRIES = 100;

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    public List<InterpretationHistoryEntry> list(UUID userId) {
        List<String> direct = InterpretationSource.directValues();
        // 두 규칙을 한 질의로 합치려면 포트가 "직접 입력이면 전부, 아니면 DONE만"이라는 도메인 규칙을
        // 알아야 한다. 질의를 둘로 두면 규칙은 여기 남고 포트는 출처와 상태만 안다.
        Stream<InterpretationJob> requested = jobs.findByUserIdAndInputSourceIn(userId, direct, MAX_ENTRIES).stream();
        Stream<InterpretationJob> detected = jobs
                .findByUserIdAndInputSourceNotInAndStatus(userId, direct, InterpretationJobStatus.DONE, MAX_ENTRIES)
                .stream();
        List<InterpretationJob> merged = Stream.concat(requested, detected)
                .sorted(Comparator.comparing(InterpretationJob::createdAt).reversed())
                .limit(MAX_ENTRIES)
                .toList();

        Map<UUID, List<ScheduleProposal>> byRequest = proposalsOf(userId, merged);
        return merged.stream()
                .map(job -> new InterpretationHistoryEntry(job, byRequest.getOrDefault(job.id(), List.of())))
                .toList();
    }

    /** 목록 전체분의 제안을 한 번에 읽는다. 요청마다 질의를 내면 기록 한 번이 N+1이다. */
    private Map<UUID, List<ScheduleProposal>> proposalsOf(UUID userId, List<InterpretationJob> requests) {
        List<UUID> firstProposalIds = requests.stream()
                .map(InterpretationJob::interpretationId)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (firstProposalIds.isEmpty()) {
            return Map.of();
        }
        List<ScheduleProposal> found = proposals.findGroupMembers(userId, firstProposalIds);
        Map<UUID, ScheduleProposal> byId =
                found.stream().collect(Collectors.toMap(ScheduleProposal::id, Function.identity()));
        Map<UUID, List<ScheduleProposal>> byGroup = found.stream()
                .filter(proposal -> proposal.groupId() != null)
                .collect(Collectors.groupingBy(ScheduleProposal::groupId));

        return requests.stream()
                .filter(job -> job.interpretationId() != null && byId.containsKey(job.interpretationId()))
                .collect(Collectors.toMap(
                        InterpretationJob::id, job -> membersOf(byId.get(job.interpretationId()), byGroup)));
    }

    /** 묶음 id가 없는 제안은 혼자다 — 한 건짜리 해석에는 묶을 것이 없다. */
    private static List<ScheduleProposal> membersOf(ScheduleProposal first, Map<UUID, List<ScheduleProposal>> byGroup) {
        return first.groupId() == null ? List.of(first) : byGroup.getOrDefault(first.groupId(), List.of(first));
    }
}
