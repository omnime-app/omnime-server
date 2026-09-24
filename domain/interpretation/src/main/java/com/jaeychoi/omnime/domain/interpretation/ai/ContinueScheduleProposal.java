package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotContinuableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNothingLeftException;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * "전부" 취소가 상한에서 잘렸을 때 <b>남은 것을 다음 묶음으로</b> 꺼낸다. "이번 주 회의 전부 취소"에 회의가 여덟이면
 * 제안은 다섯만 가리키고 셋을 남기는데, 사용자가 나머지를 처리할 길이 없었다.
 *
 * <p><b>AI를 다시 부르지 않는다.</b> 제안에 남긴 조건({@link TargetSearch#reference()})으로 찾기만 다시 돈다 — 요청이
 * 새로 생기지 않으므로 다시 보내기 횟수에도 사용 한도에도 세지 않는다.
 *
 * <p>같은 묶음의 제안들이 가리키는 일정은 <b>빼고</b> 찾는다. 수락해 지운 것은 이미 없고, 기다리거나 무시한 제안의
 * 대상은 사용자가 이미 본 것이다. 결과는 <b>새 대기 제안</b>이고 같은 묶음에 든다 — 기록에서 한 요청의 결과로 함께
 * 보이고, 수락은 늘 사용자가 한다(자동 반영하지 않는다). 원래 제안이 묶음 없이 혼자였으면 새 묶음을 만들어 둘을
 * 묶는다.
 */
@RequiredArgsConstructor
public class ContinueScheduleProposal {

    private final ScheduleProposalRepository proposals;
    private final ResolveScheduleTarget targets;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    public ScheduleProposal next(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        TargetSearch previous = proposal.targetSearch();
        if (proposal.type() != ProposalType.CANCEL
                || !previous.canSearchAgain()
                || (proposal.status() != ProposalStatus.PENDING && proposal.status() != ProposalStatus.ACCEPTED)) {
            throw new ScheduleProposalNotContinuableException(proposalId);
        }
        if (previous.remainingCount() == 0) {
            throw new ScheduleProposalNothingLeftException(proposalId);
        }

        List<ScheduleProposal> group = proposals.findGroupMembers(userId, List.of(proposalId));
        Set<UUID> alreadyShown = group.stream()
                .map(ScheduleProposal::targetScheduleIds)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());
        OffsetDateTime now =
                clock.instant().atZone(timezones.timezoneOf(userId)).toOffsetDateTime();
        ScheduleTargetResolution found = targets.resolve(
                userId, ProposalType.CANCEL, previous.reference(), now, previous.origin(), alreadyShown);
        if (!found.isResolved()) {
            throw new ScheduleProposalNothingLeftException(proposalId);
        }

        UUID groupId = proposal.groupId();
        if (groupId == null) {
            groupId = UuidV7.generate();
            proposals.assignGroup(proposalId, userId, groupId);
        }
        ScheduleProposal next = ScheduleProposal.pending(
                        userId,
                        groupId,
                        ProposalType.CANCEL,
                        found.scheduleIds(),
                        List.of(),
                        // 여러 건을 지우는 취소는 언제나 묻는다. 이어서 불러온 것도 마찬가지다.
                        ProposalReviewReason.AUTOMATION_MODE,
                        proposal.confidence(),
                        found.isTruncated(),
                        proposal.originalMessage(),
                        proposal.sourceAssetIds(),
                        proposal.proposedSchedule(),
                        proposal.trace())
                .withTargetSearch(found.searchOf(previous.reference(), previous.origin()));
        return proposals.save(next);
    }
}
