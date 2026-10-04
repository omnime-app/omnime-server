package com.jaeychoi.omnime.app.api.config;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 모임 쪽 창구 {@link TeamSchedules}를 일정 쪽 유스케이스로 채운다. 지금은 팀원이 들어왔을 때 기념일에 넣는 것({@link
 * #memberJoined})과 떠날 때 기념일의 "뺐다" 표식을 지우는 것({@link #detach})만 채웠다 — 앞으로 일정·관리자 넘기기·숨김·완전 삭제는 묶음 ②의 네 번째 PR이 채우고, 그전까지는
 * {@link TeamSchedules#NONE}처럼 "일정 없음"으로 답한다.
 */
@RequiredArgsConstructor
final class ScheduleSideTeamSchedules implements TeamSchedules {

    private final IncludeInTeamAnniversaries anniversaries;

    @Override
    public List<UpcomingTeamSchedule> upcomingOf(UUID teamId) {
        return NONE.upcomingOf(teamId);
    }

    @Override
    public Optional<Instant> latestUpcomingEndOf(UUID teamId) {
        return NONE.latestUpcomingEndOf(teamId);
    }

    @Override
    public List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId) {
        return NONE.handoverNeededBy(teamId, userId);
    }

    @Override
    public void detach(UUID teamId, UUID userId, ScheduleManagers managers) {
        // 관리자 넘기기·멤버 줄 정리는 네 번째 PR의 몫이다. 지금은 기념일의 "뺐다" 표식만 지운다 — 다시 들어오면 새 팀원이다.
        anniversaries.memberLeft(teamId, userId);
    }

    @Override
    public void hide(UUID teamId) {
        NONE.hide(teamId);
    }

    @Override
    public void unhide(UUID teamId) {
        NONE.unhide(teamId);
    }

    @Override
    public void purge(UUID teamId) {
        NONE.purge(teamId);
    }

    @Override
    public void memberJoined(UUID teamId, UUID userId) {
        anniversaries.memberJoined(teamId, userId);
    }
}
