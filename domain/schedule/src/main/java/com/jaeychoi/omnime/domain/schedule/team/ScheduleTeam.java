package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 모임 일정의 모임 쪽 사실 — {@code schedules}의 모임 칸 넷과 그 일정의 주인. {@code Schedule}에 싣지 않고 옆에서 읽는다: 일정
 * 모델은 만들고 고치는 자리가 많아 칸을 더하면 그 전부가 모임 칸을 옮겨 적어야 하고, 하나라도 빠뜨리면 고치기가 모임 칸을 지운다.
 * 모임 칸은 만들기·숨기기·주인 넘기기만 바꾸므로 따로 두는 편이 안전하다.
 *
 * @param ownerId 일정 주인({@code schedules.user_id}) — 만든 사람 또는 넘겨받은 관리자
 * @param hiddenAt 모임이 삭제 대기에 들어간 때. 있으면 모두에게 보이지 않는다
 * @param categoryType 이 일정의 성격 — 모임 일정에는 개인 종류가 없어 일정에 바로 적는다
 * @param handedOverAt 만든 사람이 모임을 떠나 주인이 넘어간 때(다시 넘어가면 그때). 비어 있으면 만든 사람이 그대로 주인이다
 * @param rosterId 근무표가 만든 근무면 그 근무표(게시본 칸 {@code roster_cells.schedule_id}가 가리킨다, 빠진 칸 포함 — 재설계 PR-C). 저장은
 *     성격 {@code SHIFT}로 한다(응답의 성격은 지금처럼 {@code PLAIN}). 근무는 그 멤버 한 사람만의 일정이고 근무표에서만 바뀐다 —
 *     모임 일정 목록에 들지 않고 앱의 고치기·지우기·참여 요청이 닿지 않는다({@link #isShift})
 * @param participantsCanEdit 참여자도 내용을 고칠 수 있나(앱의 "참여자도 수정할 수 있어요", 2026-10-09 결정). 거짓이면 참여자는
 *     체크만 하는 자리다({@link #participantRole}) — 새 모임 일정의 기본이다. 그 전에 만든 모임 일정은 참이다(지금처럼 편집)
 */
public record ScheduleTeam(
        UUID scheduleId,
        UUID ownerId,
        UUID teamId,
        TeamAudience audience,
        boolean applyOpen,
        Instant hiddenAt,
        TeamCategoryType categoryType,
        Instant handedOverAt,
        boolean participantsCanEdit,
        UUID rosterId) {

    public ScheduleTeam {
        categoryType = categoryType == null ? TeamCategoryType.PLAIN : categoryType;
        // 멤버 모두에게 보낸 일정은 늘 신청을 받는다 — DB의 CHECK와 같은 규칙이다.
        if (audience == TeamAudience.ALL && !applyOpen) {
            throw new IllegalArgumentException("a schedule for the whole team always accepts applications");
        }
    }

    /** 근무표와 이어지지 않은 모임 일정. */
    public ScheduleTeam(
            UUID scheduleId,
            UUID ownerId,
            UUID teamId,
            TeamAudience audience,
            boolean applyOpen,
            Instant hiddenAt,
            TeamCategoryType categoryType,
            Instant handedOverAt,
            boolean participantsCanEdit) {
        this(
                scheduleId,
                ownerId,
                teamId,
                audience,
                applyOpen,
                hiddenAt,
                categoryType,
                handedOverAt,
                participantsCanEdit,
                null);
    }

    /** 성격을 모르는 자리(시험·성격 전의 기록) — 일정이고, 그 전의 기록처럼 참여자도 고친다. */
    public ScheduleTeam(
            UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen, Instant hiddenAt) {
        this(scheduleId, ownerId, teamId, audience, applyOpen, hiddenAt, TeamCategoryType.PLAIN, null, true);
    }

    /**
     * 참여자(멤버 줄이 있는 사람, 주인 제외)가 실제로 받는 자리. 멤버 줄은 참여할 때 적은 편집 그대로 두고, 참여자 편집이 꺼져 있으면
     * 여기서 체크만으로 깎는다 — 설정을 바꿀 때 멤버 줄을 고쳐 쓰지 않아도 되고, 참여하는 길(답·신청 받기·기념일·투표)이 여럿이라
     * 그 전부가 설정을 따로 알 필요가 없다. 끝난 모임의 보기만({@code readOnly})처럼 판단하는 때에 정한다.
     */
    public ScheduleRole participantRole(ScheduleRole stored) {
        return stored == ScheduleRole.EDITOR && !participantsCanEdit ? ScheduleRole.CHECKER : stored;
    }

    /** 참여 신청을 받는가. 기념일은 멤버 모두가 이미 참여자라 신청을 쓰지 않는다. */
    public boolean acceptsApplications() {
        return applyOpen && !categoryType.includesWholeTeam() && !isShift();
    }

    /** 근무표가 만든 근무인가. 근무는 근무표에서만 바뀐다 — 앱의 길로는 보기와 자기 알림만이다. */
    public boolean isShift() {
        return rosterId != null;
    }

    public boolean isHidden() {
        return hiddenAt != null;
    }

    /** 만든 사람이 떠나 주인이 넘어갔는가 — 앱의 "만든 사람이 모임을 나가서 ‘…’ 님이 관리해요". */
    public boolean handedOver() {
        return handedOverAt != null;
    }

    /** 주인이 {@code to}에게 넘어간 뒤의 모임 칸. */
    public ScheduleTeam handedOverTo(UUID to, Instant at) {
        return new ScheduleTeam(
                scheduleId, to, teamId, audience, applyOpen, hiddenAt, categoryType, at, participantsCanEdit, rosterId);
    }

    /** 성격만 바꾼 모임 칸. */
    public ScheduleTeam withCategoryType(TeamCategoryType to) {
        return new ScheduleTeam(
                scheduleId,
                ownerId,
                teamId,
                audience,
                applyOpen,
                hiddenAt,
                to,
                handedOverAt,
                participantsCanEdit,
                rosterId);
    }

    /** 참여자 편집만 바꾼 모임 칸. */
    public ScheduleTeam withParticipantsCanEdit(boolean allowed) {
        return new ScheduleTeam(
                scheduleId,
                ownerId,
                teamId,
                audience,
                applyOpen,
                hiddenAt,
                categoryType,
                handedOverAt,
                allowed,
                rosterId);
    }
}
