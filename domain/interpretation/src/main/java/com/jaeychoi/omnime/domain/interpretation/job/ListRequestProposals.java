package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * 요청 하나가 낳은 제안 전부. 기록에서 그 요청을 열었을 때와, AI 대화가 한 페이지의 턴을 그릴 때 부른다.
 *
 * <p>목록과 나눠 둔 이유는 무게다. 사용자가 열어 보지 않을 요청의 제안까지 목록이 통째로 나르면,
 * 상세로 나눈 의미가 없어지고 첫 응답만 무거워진다.
 *
 * <p>잡이 가리키는 첫 건에서 <b>묶음 전체로 넓힌다</b>. {@code interpretation_id}는 컬럼 하나라 한 건만
 * 가리키지만, 사진 한 장에서 다섯 건이 나온 요청에서 사용자가 본 것은 다섯 건이다. <b>상태는 가리지 않는다</b> — 수락한 것,
 * 거절한 것, 다시 보내며 밀려난 것도 그 요청이 낳은 것이다.
 *
 * <p>아직 결과가 없는 요청은 빈 목록이다 — 없는 것이지 오류가 아니다.
 */
@RequiredArgsConstructor
public class ListRequestProposals {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;

    public List<ScheduleProposal> list(UUID userId, UUID jobId) {
        InterpretationJob job =
                jobs.findByIdAndUserId(jobId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));
        return byRequest(userId, List.of(job)).get(job.id());
    }

    /**
     * 요청 여럿의 제안을 <b>한 번에</b> 읽어 요청 id로 나눈다. 요청마다 {@link #list}를 부르면 한 페이지가 N+1이다. 준 요청은 모두
     * 키로 있고, 결과가 없는 요청은 빈 목록이다. 한 요청 안의 차례는 저장소가 돌려준 차례 그대로다.
     *
     * <p>묶음으로 넓히는 것은 저장소가 한 번에 하고, 여기서는 넓혀 온 것을 <b>첫 건과 같은 묶음인지</b>로 다시 가른다 — 묶음 id가
     * 없는 첫 건은 자기 자신뿐이다. 두 요청이 한 묶음을 나누는 일은 없다(해석 한 번이 묶음 하나다).
     */
    public Map<UUID, List<ScheduleProposal>> byRequest(UUID userId, Collection<InterpretationJob> requests) {
        List<UUID> firstIds = requests.stream()
                .map(InterpretationJob::interpretationId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<ScheduleProposal> found = firstIds.isEmpty() ? List.of() : proposals.findGroupMembers(userId, firstIds);
        Map<UUID, ScheduleProposal> byId =
                found.stream().collect(Collectors.toMap(ScheduleProposal::id, Function.identity()));
        return requests.stream()
                .collect(Collectors.toMap(
                        InterpretationJob::id,
                        request -> membersOf(byId.get(request.interpretationId()), found),
                        (left, right) -> left));
    }

    private static List<ScheduleProposal> membersOf(ScheduleProposal first, List<ScheduleProposal> found) {
        if (first == null) {
            return List.of();
        }
        return found.stream()
                .filter(proposal -> proposal.id().equals(first.id())
                        || (first.groupId() != null && first.groupId().equals(proposal.groupId())))
                .toList();
    }
}
