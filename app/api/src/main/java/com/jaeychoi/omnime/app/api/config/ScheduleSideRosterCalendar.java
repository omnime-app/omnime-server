package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 쪽 창구 {@link RosterCalendar}를 모임 일정의 길로 채운다(근무표 서버 설계 4절 A). 만들기는 모임 일정 만들기의 근무 길
 * ({@link CreateTeamSchedule#createShift}) — 멤버 확인·모임 상태·끝나는 날·수정 기록의 첫 줄을 그대로 탄다. 이름·시각 고치기와 지우기는
 * 앱의 길(권한 문)을 지나지 않고 일정 저장소에 바로 한다: 근무는 앱에서 보기만이라(그 문이 막는다) 근무표만 고친다. 지우기는 지움 표시다
 * ({@link ScheduleDeletedVia#ROSTER}, 되살리지 않는다).
 *
 * <p>근무표를 잠근 트랜잭션 안에서 불린다 — 일정과 근무표의 칸이 한 커밋이다.
 */
@RequiredArgsConstructor
final class ScheduleSideRosterCalendar implements RosterCalendar {

    private final CreateTeamSchedule createTeamSchedule;
    private final ScheduleRepository schedules;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;

    @Override
    public Optional<UUID> create(ShiftEntry entry) {
        if (teams.roleOf(entry.teamId(), entry.userId()).isEmpty()) {
            return Optional.empty();
        }
        NewSchedule shift = new NewSchedule(
                entry.title(),
                entry.notes(),
                entry.startAt(),
                entry.endAt(),
                false,
                entry.timezone().getId(),
                entry.location(),
                null,
                null,
                entry.reminderMinutesBefore(),
                ScheduleRecurrence.NONE,
                null);
        return Optional.of(createTeamSchedule
                .createShift(entry.userId(), entry.teamId(), entry.rosterId(), shift)
                .id());
    }

    /**
     * 근무표만 지나는 길 — 근무의 내용 막기({@code Schedule#applying})를 지나지 않고 근무를 근무표 값(이름·시각·장소·메모)으로 맞춘다. 미리
     * 알림은 근무표의 미리 알림이 바뀐 게시에서만 덮는다.
     */
    @Override
    public boolean update(UUID scheduleId, ShiftEntry entry, boolean withReminders) {
        return schedules
                .update(
                        scheduleId,
                        entry.userId(),
                        current -> current.isShift()
                                ? current.asShiftMovedTo(
                                        entry.title(),
                                        entry.startAt(),
                                        entry.endAt(),
                                        entry.timezone(),
                                        entry.location(),
                                        entry.notes(),
                                        withReminders ? entry.reminderMinutesBefore() : null)
                                : current.requireUserWritable())
                .filter(Schedule::isShift)
                .isPresent();
    }

    @Override
    public boolean isAlive(UUID scheduleId) {
        return records.teamOf(scheduleId).isPresent();
    }

    /** 살아 있던 근무만 지웠다고 센다 — 이미 지운 근무(빼는 순간 지웠다)는 다시 세지 않는다. */
    @Override
    public boolean remove(UUID scheduleId, UUID by) {
        if (!isAlive(scheduleId)) {
            return false;
        }
        schedules.deleteById(scheduleId, ScheduleDeletion.by(by, ScheduleDeletedVia.ROSTER));
        return true;
    }

    @Override
    public int removeAll(UUID rosterId, UUID by) {
        List<UUID> shifts = records.ofRoster(rosterId);
        shifts.forEach(scheduleId -> remove(scheduleId, by));
        return shifts.size();
    }
}
