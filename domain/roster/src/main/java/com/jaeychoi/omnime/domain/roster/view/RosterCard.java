package com.jaeychoi.omnime.domain.roster.view;

import java.time.Instant;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;

/**
 * 모임 상세의 근무표 카드 하나(화면 6-2) — 보는 사람과 상태에 맞춰 칸이 찬다. 그 사람에게 없는 칸은 비어 있다.
 *
 * @param openWarnings 다듬기의 허용되지 않은 경고 수. 모임장의 만드는 중·다듬기 카드에만
 * @param memberCount 근무할 멤버 수. 모임장의 신청 받기 카드에만
 * @param requestDeadline 신청 마감. 신청 받기 카드에만
 * @param submittedCount 신청을 보낸 근무할 멤버 수. 모임장의 신청 받기 카드에만
 * @param mySubmittedAt 내가 신청을 보낸 때. 신청 받기 카드이고 내가 근무할 멤버이며 보냈을 때만
 * @param today 오늘 근무. 게시된 카드에만
 * @param myNext 내 다음 근무. 게시된 카드이고 내가 근무할 멤버일 때만. 남은 근무가 없으면 비어 있다
 * @param myWorkDays 이 근무표에서 내 근무 날 수. 게시된 카드이고 내가 근무할 멤버일 때만
 * @param myWeekendDays 그중 토·일
 * @param candidateCount 고를 수 있는 대안 수. 모임장의 대안 고르기 카드에만
 * @param solveOutcome 계산이 낸 결과(SHORTAGE·PROVEN_IMPOSSIBLE·TIMED_OUT). 모임장의 계산 실패 카드에만 — 계산이 터져 결과가 없으면 비어
 *     있다
 * @param pendingSwapApprovals 모임장의 승인을 기다리는 근무 바꾸기 수 — 모임장의 게시된 카드에만("승인할 근무 바꾸기 2")
 * @param swapsToAnswer 내가 답할 근무 바꾸기 수 — 게시된 카드이고 내가 근무할 멤버일 때만("답할 근무 바꾸기 2", 기획 2026-10-30 Q3)
 */
public record RosterCard(
        Roster roster,
        RosterCardState state,
        Integer openWarnings,
        Integer memberCount,
        Instant requestDeadline,
        TodayShifts today,
        NextShift myNext,
        Integer myWorkDays,
        Integer myWeekendDays,
        Integer submittedCount,
        Instant mySubmittedAt,
        Integer candidateCount,
        SolveOutcome solveOutcome,
        Integer pendingSwapApprovals,
        Integer swapsToAnswer) {

    /** 답할 근무 바꾸기 칸 없이. */
    public RosterCard(
            Roster roster,
            RosterCardState state,
            Integer openWarnings,
            Integer memberCount,
            Instant requestDeadline,
            TodayShifts today,
            NextShift myNext,
            Integer myWorkDays,
            Integer myWeekendDays,
            Integer submittedCount,
            Instant mySubmittedAt,
            Integer candidateCount,
            SolveOutcome solveOutcome,
            Integer pendingSwapApprovals) {
        this(
                roster,
                state,
                openWarnings,
                memberCount,
                requestDeadline,
                today,
                myNext,
                myWorkDays,
                myWeekendDays,
                submittedCount,
                mySubmittedAt,
                candidateCount,
                solveOutcome,
                pendingSwapApprovals,
                null);
    }

    /** 근무 바꾸기 칸 없이. */
    public RosterCard(
            Roster roster,
            RosterCardState state,
            Integer openWarnings,
            Integer memberCount,
            Instant requestDeadline,
            TodayShifts today,
            NextShift myNext,
            Integer myWorkDays,
            Integer myWeekendDays,
            Integer submittedCount,
            Instant mySubmittedAt,
            Integer candidateCount,
            SolveOutcome solveOutcome) {
        this(
                roster,
                state,
                openWarnings,
                memberCount,
                requestDeadline,
                today,
                myNext,
                myWorkDays,
                myWeekendDays,
                submittedCount,
                mySubmittedAt,
                candidateCount,
                solveOutcome,
                null);
    }

    /** 계산 칸 없이. */
    public RosterCard(
            Roster roster,
            RosterCardState state,
            Integer openWarnings,
            Integer memberCount,
            Instant requestDeadline,
            TodayShifts today,
            NextShift myNext,
            Integer myWorkDays,
            Integer myWeekendDays,
            Integer submittedCount,
            Instant mySubmittedAt) {
        this(
                roster,
                state,
                openWarnings,
                memberCount,
                requestDeadline,
                today,
                myNext,
                myWorkDays,
                myWeekendDays,
                submittedCount,
                mySubmittedAt,
                null,
                null);
    }

    /** 신청 칸 없이. */
    public RosterCard(
            Roster roster,
            RosterCardState state,
            Integer openWarnings,
            Integer memberCount,
            Instant requestDeadline,
            TodayShifts today,
            NextShift myNext,
            Integer myWorkDays,
            Integer myWeekendDays) {
        this(
                roster,
                state,
                openWarnings,
                memberCount,
                requestDeadline,
                today,
                myNext,
                myWorkDays,
                myWeekendDays,
                null,
                null,
                null,
                null);
    }
}
