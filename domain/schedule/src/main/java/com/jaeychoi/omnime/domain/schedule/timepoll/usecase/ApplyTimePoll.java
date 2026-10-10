package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollApplyNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 고른 멤버에게 묻는 투표에 참여를 신청한다({@code POST /v1/time-polls/{pollId}/apply}, 설계 4절 ③). <b>승인 없이 바로</b> 물어본
 * 사람이 된다(APPLIED, 아직 고르지 않음) — 아직 일정이 아니라 승인할 것이 없고, 정한 뒤 되면 참여, 아니면 불참이 된다(정함 Q-S1).
 * 알림은 없다.
 *
 * <p>모임 멤버만, 모으는 중이고 신청을 받는 고른 멤버 투표에만. 이미 물어본 사람이면 아무것도 하지 않는다(그대로 200). 투표 행을
 * 잠그고 다시 읽은 뒤 판단한다.
 */
public class ApplyTimePoll {

    private final TimePolls polls;
    private final TeamDirectory teams;
    private final BlockedPeople blocked;

    public ApplyTimePoll(TimePolls polls, TeamDirectory teams) {
        this(polls, teams, BlockedPeople.NONE);
    }

    /** 차단 관계인 사람이 만든 투표는 보이지 않는 투표다 — 신청할 수도 없다(T1·T2). */
    public ApplyTimePoll(TimePolls polls, TeamDirectory teams, BlockedPeople blocked) {
        this.polls = polls;
        this.teams = teams;
        this.blocked = blocked;
    }

    /**
     * @return 신청한 뒤의 투표
     * @throws TimePollNotFoundException 투표가 없거나 그 모임 멤버가 아니다(404)
     * @throws TimePollClosedException 모으는 중이 아니다(409)
     * @throws TimePollApplyNotAllowedException 멤버 모두에게 묻거나 신청을 받지 않는 투표다(409)
     */
    @Transactional
    public TimePoll apply(UUID userId, UUID pollId) {
        TimePoll poll = polls.lock(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        if (teams.roleOf(poll.teamId(), userId).isEmpty() || blocked.between(userId, poll.createdBy())) {
            throw new TimePollNotFoundException(pollId);
        }
        if (polls.membersOf(pollId).stream().anyMatch(member -> member.userId().equals(userId))) {
            return poll;
        }
        if (!poll.isOpen()) {
            throw new TimePollClosedException(pollId, poll.status());
        }
        if (poll.audience() != TeamAudience.SELECTED || !poll.applyOpen()) {
            throw new TimePollApplyNotAllowedException(pollId);
        }
        polls.addMember(pollId, TimePollMember.asked(userId, TimePollJoinedVia.APPLIED));
        return poll;
    }
}
