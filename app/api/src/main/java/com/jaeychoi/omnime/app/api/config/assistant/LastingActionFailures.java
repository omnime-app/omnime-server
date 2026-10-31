package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import com.jaeychoi.omnime.app.api.controller.RosterErrorSentences;
import com.jaeychoi.omnime.domain.assistant.action.ActionFailures;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapNotFoundException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.overtime.NotAShiftException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategoryRequiredException;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestDecidedException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestNotFoundException;
import com.jaeychoi.omnime.domain.team.manage.TeamMemberNotFoundException;
import com.jaeychoi.omnime.domain.team.manage.TeamNotRestorableException;

/**
 * 확인 카드를 눌렀다가 막힌 까닭 중 <b>다시 눌러도 될 수 없는</b> 것 — 끝났거나 없어진 대상, 마감·확정된 조율, 꽉 찬 모임, 이미 정해진
 * 신청(2026-10-28 점검 C, 사용자 Q2). 그 카드는 닫히고 한 줄이 남는다. 글은 앱의 같은 오류({@code ApiExceptionHandler})와 같다.
 *
 * 근무표·근무 바꾸기는 지난날·마감·닫힘·남이 맡음이다(2026-10-30). 개인 근무 카드는 없어진 근무·근무 종류다(2026-11-01).
 *
 * <p>여기 없는 것(그사이 바뀜·요금제 한도·앞으로 일정이 있어 못 지움 등)은 사람이 무언가 하면 풀리므로 카드를 기다림으로 둔다.
 */
public final class LastingActionFailures implements ActionFailures {

    /** 근무표 카드가 다시 눌러도 될 수 없는 까닭 — 지난날, 마감된 신청, 이미 답한 물어보기. */
    private static final Set<RosterStateException.Reason> LASTING_ROSTER_STATES = EnumSet.of(
            RosterStateException.Reason.DAY_PASSED,
            RosterStateException.Reason.REQUESTS_CLOSED,
            RosterStateException.Reason.ASK_CLOSED);

    /** 근무 바꾸기 카드가 다시 눌러도 될 수 없는 까닭 — 닫혔다·마감됐다·바뀌었다·남이 맡았다·이미 답했다. */
    private static final Set<RosterSwapStateException.Reason> LASTING_SWAP_STATES = EnumSet.of(
            RosterSwapStateException.Reason.EXPIRED,
            RosterSwapStateException.Reason.STALE,
            RosterSwapStateException.Reason.TAKEN,
            RosterSwapStateException.Reason.NOT_ALLOWED);

    @Override
    public Optional<String> lastingMessageOf(RuntimeException refused) {
        return Optional.ofNullable(
                switch (refused) {
                    case TeamEndedException ended -> "끝난 모임이에요.";
                    case TeamUnavailableException unavailable -> unavailable.reason()
                                    == TeamUnavailableException.Reason.ENDED
                            ? "끝난 모임이에요."
                            : "모임을 찾지 못했어요.";
                    case TeamNotFoundException gone -> "모임을 찾지 못했어요.";
                    case TeamFullException full -> "모임이 꽉 찼어요.";
                    case TeamMemberNotFoundException left -> "이 모임의 멤버가 아니에요.";
                    case TeamJoinRequestDecidedException decided -> "이미 처리된 가입 신청이에요.";
                    case TeamJoinRequestNotFoundException gone -> "가입 신청을 찾지 못했어요.";
                    case TeamNotRestorableException late -> "되살릴 수 있는 기간이 지났어요.";
                    case TimePollClosedException closed -> closed.status() == TimePollStatus.CANCELED
                                    || closed.status() == TimePollStatus.EXPIRED
                            ? "이미 끝난 일정 조율이에요."
                            : "응답이 마감됐어요.";
                    case TimePollAlreadyDecidedException decided -> "이미 일정을 확정했어요.";
                    case TimePollNotFoundException gone -> "일정 조율을 찾지 못했어요.";
                    case ScheduleNotFoundException gone -> "일정을 찾지 못했어요.";
                    case NotAShiftException gone -> "근무를 찾지 못했어요.";
                    case ShiftCategoryRequiredException gone -> "근무 종류를 찾지 못했어요.";
                    case MemoNotFoundException gone -> "메모를 찾지 못했어요.";
                    case RosterNotFoundException gone -> "근무표를 찾지 못했어요.";
                    case RosterSwapNotFoundException gone -> "근무 바꾸기를 찾지 못했어요.";
                    case RosterStateException state -> LASTING_ROSTER_STATES.contains(state.reason())
                            ? RosterErrorSentences.of(state)
                            : null;
                    case RosterSwapStateException state -> LASTING_SWAP_STATES.contains(state.reason())
                            ? RosterErrorSentences.of(state)
                            : null;
                    default -> null;
                });
    }
}
