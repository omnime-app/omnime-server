package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotSearchableException;

import lombok.RequiredArgsConstructor;

/**
 * 대기 중인 제안의 대상을 <b>같은 조건으로 다시 찾는다.</b> 찾다가 고장 난 제안({@code LOOKUP_FAILED})을 위한
 * 자리다 — 사용자가 설명을 고칠 일이 아니라 그냥 다시 찾으면 된다.
 *
 * <p><b>AI를 다시 부르지 않는다.</b> 모델이 뽑아 둔 조건({@link TargetSearch#reference()})을 그대로 쓰고
 * 조회와 점수만 다시 돈다. 그래서 다시 보내기 횟수에도 사용 한도에도 세지 않는다 — 요청이 새로 생기지 않는다.
 *
 * <p>결과로 제안의 대상·후보·묻는 이유·찾은 사정을 통째로 갈아 끼운다. <b>대상을 정했더라도 반영하지 않는다</b>
 * — 사용자는 카드를 보고 있고, 다시 찾은 결과를 확인한 뒤 수락한다. 그래서 정했을 때의 이유는
 * {@code AUTOMATION_MODE}다.
 *
 * <p>서버가 이미 대상을 정한 제안은 다시 찾지 않는다. 사용자가 본 대상이 말없이 바뀌면 안 된다.
 */
@RequiredArgsConstructor
public class ResolveProposalTargetAgain {

    private final ScheduleProposalRepository proposals;
    private final ResolveScheduleTarget targets;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    public ScheduleProposal resolve(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (proposal.status() != ProposalStatus.PENDING) {
            throw new ScheduleProposalAlreadyResolvedException(proposalId, proposal.status());
        }
        if (!proposal.targetScheduleIds().isEmpty()) {
            throw new ScheduleProposalTargetAlreadyChosenException(proposalId);
        }
        TargetSearch previous = proposal.targetSearch();
        // 코스 고치기는 여정만 찾는다(CourseTargets). 여기의 다시 찾기는 여정이 아닌 일정까지 대상으로 정하므로 받지 않는다.
        if (proposal.type() == ProposalType.CREATE
                || proposal.type() == ProposalType.EDIT_COURSE
                || !previous.canSearchAgain()) {
            throw new ScheduleProposalTargetNotSearchableException(proposalId);
        }

        // "지금"은 다시 찾는 순간의 것이다. 조건의 날짜는 해석할 때 이미 절대 시각으로 풀려 있어, 여기서
        // 쓰이는 것은 날짜를 말하지 않은 요청의 기준점뿐이다.
        OffsetDateTime now =
                clock.instant().atZone(timezones.timezoneOf(userId)).toOffsetDateTime();
        ScheduleTargetResolution target =
                targets.resolve(userId, proposal.type(), previous.reference(), now, previous.origin());
        ProposalReviewReason reason =
                target.isResolved() ? ProposalReviewReason.AUTOMATION_MODE : target.unresolvedReason();
        ScheduleProposal retargeted = proposal.retargeted(
                target.scheduleIds(),
                target.candidateIds(),
                reason,
                target.isTruncated(),
                target.searchOf(previous.reference(), previous.origin()));
        return proposals.saveRetargeted(retargeted);
    }
}
