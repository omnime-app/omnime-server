package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleTypeChangeNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 성격을 바꾼다({@code PUT /v1/schedules/{id}/team/category-type}). 일정 주인만 — 참여자는 403
 * {@code SCHEDULE_OWNER_ONLY}. 정리 규칙은 개인 종류의 성격 바꾸기와 <b>같은 것</b>을 쓴다({@link
 * ScheduleCategoryTypeChangePlan#reshape}) — 할 일에서 나가면 단계를 메모로 옮기고, 반복을 새 성격에 맞추고, 여정이면 날짜로만
 * 잡는다. 완료·체크 기록은 지우지 않으므로 챌린지로 오가면 체크 방식(사람마다 ↔ 하나로 함께)만 바뀌고 지난 기록은 남는다.
 *
 * <p>기념일과 다른 성격 사이는 오가지 못한다(409 {@code TEAM_SCHEDULE_TYPE_CHANGE_NOT_ALLOWED}). 성격과 정리는 한 트랜잭션이다.
 * 성격과 정리 규칙을 함께 아는 곳이 {@code app:api}뿐이라 여기 둔다.
 */
@RequiredArgsConstructor
public final class ChangeTeamScheduleType {

    private final ResolveScheduleAccess access;
    private final TeamScheduleRecords records;
    private final ScheduleRepository schedules;
    private final ScheduleCategoryTypeChangePlan plan;
    private final TransactionTemplate transactionTemplate;
    /** 성격을 바꾸며 반복·종일이 바뀌면 새 성격의 규칙으로 다시 묻는다. */
    private final TeamScheduleChanges teamChanges;
    /** 수정 기록 — 성격과, 성격을 따라 바뀐 반복·메모·하위 작업을 한 줄로 남긴다. */
    private final RecordScheduleEdit edits;

    /** 수정 기록을 모르는 조립. */
    public ChangeTeamScheduleType(
            ResolveScheduleAccess access,
            TeamScheduleRecords records,
            ScheduleRepository schedules,
            ScheduleCategoryTypeChangePlan plan,
            TransactionTemplate transactionTemplate,
            TeamScheduleChanges teamChanges) {
        this(access, records, schedules, plan, transactionTemplate, teamChanges, RecordScheduleEdit.none());
    }

    /** 다시 묻기를 모르는 조립. */
    public ChangeTeamScheduleType(
            ResolveScheduleAccess access,
            TeamScheduleRecords records,
            ScheduleRepository schedules,
            ScheduleCategoryTypeChangePlan plan,
            TransactionTemplate transactionTemplate) {
        this(access, records, schedules, plan, transactionTemplate, TeamScheduleChanges.none());
    }

    /**
     * @param recurrence 챌린지로 바꿀 때 쓸 반복(개인 성격 바꾸기와 같다). 비우면 지금 반복 그대로다
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 주인이 아니다 · 끝난 모임이다(403)
     * @throws TeamScheduleTypeChangeNotAllowedException 기념일과 다른 성격 사이다(409)
     */
    public void change(UUID userId, UUID scheduleId, TeamCategoryType to, String recurrence) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        ScheduleTeam team = records.teamOf(scheduleId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        TeamCategoryType from = team.categoryType();
        if (from == to) {
            return;
        }
        if (from.includesWholeTeam() || to.includesWholeTeam()) {
            throw new TeamScheduleTypeChangeNotAllowedException(scheduleId, from, to);
        }
        Schedule before = edits.around(
                userId,
                scheduleId,
                granted.ownerId(),
                () -> transactionTemplate.execute(status -> {
                    Schedule schedule = schedules
                            .findByIdAndUserId(scheduleId, granted.ownerId())
                            .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
                    plan.reshape(
                            schedule, CategoryType.valueOf(from.name()), CategoryType.valueOf(to.name()), recurrence);
                    records.attach(team.withCategoryType(to));
                    return schedule;
                }));
        // 새 성격의 규칙으로 견준다 — 챌린지로 가며 반복이 붙었거나 여정으로 가며 날짜로만 잡혔으면 다시 묻는다.
        schedules
                .findByIdAndUserId(scheduleId, granted.ownerId())
                .ifPresent(after -> teamChanges.seriesChanged(userId, before, after));
    }
}
