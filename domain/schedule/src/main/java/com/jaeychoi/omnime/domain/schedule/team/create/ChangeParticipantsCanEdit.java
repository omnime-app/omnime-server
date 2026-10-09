package com.jaeychoi.omnime.domain.schedule.team.create;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 "참여자도 수정할 수 있어요"를 바꾼다({@code PUT /v1/schedules/{id}/team/participants-can-edit}, 2026-10-09 결정). 일정
 * 주인만 — 참여자는 403 {@code SCHEDULE_OWNER_ONLY}, 끝난 모임은 403 {@code SCHEDULE_READ_ONLY}다.
 *
 * <p>모임 칸 하나만 바꾼다. 멤버 줄은 고쳐 쓰지 않는다 — 참여자가 받는 자리는 권한 판단이 이 값으로 정한다
 * ({@link ScheduleTeam#participantRole}). 일정 행의 {@code @Version}도 건드리지 않는다: 내용이 바뀐 것이 아니라 고치던 참여자가 충돌할
 * 까닭이 없다. 끈 뒤에 고치기를 보내면 그때 403 {@code SCHEDULE_CHECK_ONLY}다.
 */
@RequiredArgsConstructor
public class ChangeParticipantsCanEdit {

    private final ResolveScheduleAccess access;
    private final TeamScheduleRecords records;
    /** 수정 기록 — 바뀌었을 때 한 줄. */
    private final RecordScheduleEdit edits;

    /** 수정 기록을 모르는 조립. */
    public ChangeParticipantsCanEdit(ResolveScheduleAccess access, TeamScheduleRecords records) {
        this(access, records, RecordScheduleEdit.none());
    }

    /**
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws SchedulePermissionDeniedException 주인이 아니다 · 끝난 모임이다(403)
     */
    public void change(UUID userId, UUID scheduleId, boolean participantsCanEdit) {
        access.of(userId, scheduleId).requireOwner();
        ScheduleTeam team = records.teamOf(scheduleId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (team.participantsCanEdit() != participantsCanEdit) {
            records.attach(team.withParticipantsCanEdit(participantsCanEdit));
            edits.participantsCanEditChanged(userId, scheduleId, team.participantsCanEdit(), participantsCanEdit);
        }
    }
}
