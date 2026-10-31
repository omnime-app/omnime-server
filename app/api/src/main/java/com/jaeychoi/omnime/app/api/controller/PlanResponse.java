package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.billing.UserPlan;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;

/**
 * 한 사람의 요금제. 내 요금제 조회와 구매 직후 응답이 같은 모양을 준다 — 앱은 산 직후 받은 이것으로 바로
 * 화면을 바꾼다.
 *
 * @param plan {@code free} 또는 {@code plus}
 * @param source {@code DEFAULT}(아무것도 사지 않음), {@code SUBSCRIPTION}, {@code GRANT}(관리자가 줌)
 * @param expiresAt 이 요금제가 끝나는 시각. 무료면 없다
 * @param purchasable 지금 파는 상품이 있는지. 거짓이면 앱은 결제 화면을 그리지 않는다
 */
public record PlanResponse(
        String plan, String source, Instant expiresAt, boolean adFree, boolean purchasable, Limits limits) {

    static PlanResponse from(
            UserPlan plan, boolean purchasable, RosterLimits rosterLimits, ShiftBatchLimit shiftBatchLimit) {
        return new PlanResponse(
                plan.plan().key(),
                plan.source().name(),
                plan.expiresAt(),
                plan.adFree(),
                purchasable,
                Limits.from(plan.limits(), rosterLimits, shiftBatchLimit));
    }

    /**
     * 음성 두 값은 앱이 막는다. 녹음은 서버로 오지 않는다.
     *
     * <p>{@code maxCategories}는 서버가 막지만 앱도 함께 안다 — 만들려다 막히기 <b>전에</b> 몇 개까지인지
     * 보여야 한다. 402를 받고서야 알게 하면 이름과 색을 다 고른 뒤에 안 된다고 말하는 것이 된다.
     * <b>심어 준 기본 다섯도 이 수에 든다</b> — 목록에 보이는 줄 수가 곧 쓴 수다.
     *
     * <p>{@code maxStepsPerSchedule}도 같은 이유로 앱이 안다. 줄을 적다 저장에서 막히기 전에 "＋ 하위 작업
     * 추가"를 거둔다.
     *
     * <p>{@code maxNotesLength}는 메모 글자 수다. 캘린더 동기화로 들어온 메모는 이보다 길 수 있다 — 앱은 넘은 메모를 빨갛게
     * 알리고 저장과 AI 분석을 막는다. 서버도 사용자의 저장과 AI 요청은 402 {@code SCHEDULE_NOTES_LIMIT}로 막는다.
     *
     * <p>{@code maxMemos}·{@code maxMemoLength}는 메모장의 메모 수와 한 장의 글자 수다. 서버가 402 {@code MEMO_COUNT_LIMIT}·
     * {@code MEMO_LENGTH_LIMIT}로 막고, 앱은 쓰기 전에 알린다. 개수는 새로 쓸 때만 막는다.
     *
     * <p>{@code maxInterpretationTextLength}는 AI 요청 한 번에 보낼 수 있는 글의 총 글자 수다(고른 메모와 직접 적은 글을 합친 것).
     * 앱이 고르는 화면에서 미리 막고, 서버도 {@code POST /v1/schedule-interpretations}에서 402 {@code INTERPRETATION_TEXT_LIMIT}로
     * 막는다. 음성으로 받아쓴 글은 세지 않는다 — 그쪽은 {@code voiceCharacters}로 앱이 막는다.
     *
     * <p>{@code maxTeams}는 함께할 수 있는 모임 수(내 요금제), {@code maxMembersPerTeam}은 내가 모임장인 모임 하나의 멤버 수(모임장
     * 포함)다. 다른 사람이 모임장인 모임의 자리는 그 모임장의 요금제를 따르므로 모임 상세의 {@code maxMembers}를 본다.
     *
     * <p>{@code maxRosterMembers}·{@code maxRosterPeriodDays}·{@code maxRosterMemberDays}는 근무표 하나의 크기 상한
     * ({@code plans.roster})이다. 지금은 요금제마다 다르지 않지만 앱이 상한을 읽는 자리가 여기라 함께 싣는다. 앱은 만들기 폼·근무할
     * 멤버 편집에서 이 수로 미리 막고, 서버도 400 {@code ROSTER_MEMBER_LIMIT}·{@code ROSTER_PERIOD_TOO_LONG}·
     * {@code ROSTER_MEMBER_DAYS_LIMIT}로 막는다.
     *
     * <p>{@code maxShiftDaysPerBatch}는 개인 근무 여러 날 만들기 한 번에 담는 날 수({@code plans.shift}, 기본 62)다. 요금제마다 다르지
     * 않다. 앱이 2장(주간·월간 채우기)에서 미리 막고, 서버도 400 {@code SHIFT_BATCH_LIMIT}로 막는다.
     */
    public record Limits(
            int monthlyInterpretations,
            int maxIntegrations,
            int maxRoomsPerIntegration,
            int voiceSeconds,
            int voiceCharacters,
            int maxCategories,
            int maxStepsPerSchedule,
            int maxNotesLength,
            int maxMemos,
            int maxMemoLength,
            int maxInterpretationTextLength,
            int maxTeams,
            int maxMembersPerTeam,
            int maxRosterMembers,
            int maxRosterPeriodDays,
            int maxRosterMemberDays,
            int maxShiftDaysPerBatch) {

        static Limits from(PlanLimits limits, RosterLimits roster, ShiftBatchLimit shift) {
            return new Limits(
                    limits.monthlyInterpretations(),
                    limits.maxIntegrations(),
                    limits.maxRoomsPerIntegration(),
                    limits.voiceSeconds(),
                    limits.voiceCharacters(),
                    limits.maxCategories(),
                    limits.maxStepsPerSchedule(),
                    limits.maxNotesLength(),
                    limits.maxMemos(),
                    limits.maxMemoLength(),
                    limits.maxInterpretationTextLength(),
                    limits.maxTeams(),
                    limits.maxMembersPerTeam(),
                    roster.maxMembers(),
                    roster.maxPeriodDays(),
                    roster.maxMemberDays(),
                    shift.maxDaysPerBatch());
        }
    }
}
