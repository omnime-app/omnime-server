package com.jaeychoi.omnime.domain.schedule.team.list;

import java.util.List;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/**
 * 모임 화면 일정 칸의 한 줄.
 *
 * @param schedule 주인의 일정 그대로(알림은 줄에 싣지 않는다)
 * @param participantCount 함께하는 사람 수 — 주인 포함
 * @param pendingApplications 기다리는 참여 신청 수. 주인에게만 있다
 * @param creatorName 주인의 닉네임. 익명화된 사람이면 비어 있다
 * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 그때 {@code creatorName}은 넘겨받은 관리자다
 * @param participantsCanEdit 참여자도 내용을 고칠 수 있나({@link com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam#participantsCanEdit})
 * @param dismissed 이 사람이 관심 없음으로 두었다. 자리가 {@link MyPlace#CAN_APPLY}일 때만 참일 수 있다
 * @param participantPreview 함께하는 사람 중 앞의 {@link ListTeamSchedules#PREVIEW_SIZE}명 — 주인이 먼저, 그다음 멤버가 들어온
 *     차례. 전체 수는 {@code participantCount}다
 */
public record TeamScheduleRow(
        Schedule schedule,
        MyPlace myPlace,
        TeamCategoryType categoryType,
        int participantCount,
        Integer pendingApplications,
        Reconfirm reconfirm,
        String creatorName,
        boolean handedOver,
        boolean participantsCanEdit,
        boolean dismissed,
        List<TeamSchedulePerson> participantPreview) {

    public TeamScheduleRow {
        participantPreview = List.copyOf(participantPreview);
    }
}
