package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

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

    /** 한 페이지의 크기. 무한 스크롤이라 총 개수는 세지 않는다. */
    public static final int PAGE_SIZE = 10;

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    public CursorPage<InterpretationHistoryEntry> list(UUID userId, String cursor) {
        UUID afterId = cursor == null
                ? null
                : InterpretationHistoryCursor.decode(cursor).lastId();
        // 한 건 더 불러 다음 페이지가 있는지 본다. 총 개수를 세면 목록 질의와 별개의 조회가 하나 더 든다.
        List<InterpretationJob> found = jobs.findHistoryPage(
                userId, InterpretationSource.directValues(), InterpretationJobStatus.DONE, afterId, PAGE_SIZE + 1);

        boolean hasNext = found.size() > PAGE_SIZE;
        List<InterpretationJob> page = hasNext ? found.subList(0, PAGE_SIZE) : found;
        Map<UUID, List<ScheduleProposal>> byRequest = proposalsOf(userId, page);
        List<InterpretationHistoryEntry> entries = page.stream()
                .map(job -> new InterpretationHistoryEntry(job, byRequest.getOrDefault(job.id(), List.of())))
                .toList();
        String nextCursor = hasNext && !page.isEmpty()
                ? new InterpretationHistoryCursor(page.getLast().id()).encode()
                : null;
        return new CursorPage<>(entries, nextCursor, hasNext);
    }

    /** 한 페이지분의 제안을 한 번에 읽는다. 요청마다 질의를 내면 기록 한 번이 N+1이다. */
    private Map<UUID, List<ScheduleProposal>> proposalsOf(UUID userId, List<InterpretationJob> requests) {
        List<UUID> firstProposalIds = requests.stream()
                .map(InterpretationJob::interpretationId)
                .filter(Objects::nonNull)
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
