package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;

/** 모임 쪽이 부르는 떼어 내기(나가기·내보내기·되살리기에서 빠짐)가 기념일의 "뺐다" 표식을 지워, 다시 들어오면 새 팀원이 된다. */
class ScheduleSideTeamSchedulesTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

    @Test
    void detachingClearsTheAnniversaryOptOutMarkers() {
        InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
        InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
        InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
        UUID team = UUID.randomUUID();
        UUID creator = UUID.randomUUID();
        UUID leaver = UUID.randomUUID();
        UUID birthday = UUID.randomUUID();
        records.attach(birthday, creator, team, TeamAudience.ALL, true, TeamCategoryType.ANNIVERSARY);
        records.save(TeamScheduleRequest.pending(birthday, leaver, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.CANCELED, leaver, NOW));
        ScheduleSideTeamSchedules side = new ScheduleSideTeamSchedules(new IncludeInTeamAnniversaries(
                records, new InMemoryShareLinks(schedules, members), Clock.fixed(NOW, ZoneOffset.UTC)));

        side.detach(team, leaver, ScheduleManagers.automatic());

        assertThat(records.requestsOf(birthday, leaver)).isEmpty();
    }
}
