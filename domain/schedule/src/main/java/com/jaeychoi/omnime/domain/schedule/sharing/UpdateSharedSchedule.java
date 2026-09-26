package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 앱의 일정 수정(PATCH). 소유자는 지금 그대로이고, 함께하는 사람은 한 요청을 둘로 가른다.
 *
 * <ul>
 *   <li>카테고리·알림 — <b>그 사람의 것</b>이라 멤버 행에 적는다. 보기만 가능해도 바꿀 수 있다
 *   <li>나머지(제목·시각·장소·메모·반복·색) — 함께 보는 값이라 소유자의 일정에 적는다. 편집 가능이어야 한다(체크만
 *       가능이면 403 {@code CHECK_ONLY}). 그 사람에게 가린 칸(메모·장소)은 보내도 적지 않는다
 * </ul>
 *
 * <p>함께 보는 값이 실제로 바뀌었을 때만 마지막 수정을 적는다. 앱은 PATCH에 모든 칸을 실어 보내므로 "보낸 칸이 있다"는
 * 바뀌었다는 뜻이 아니다 — 카테고리만 바꾼 사람이 "마지막 수정"이 되면 안 된다.
 */
@RequiredArgsConstructor
public class UpdateSharedSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleRepository schedules;
    private final UpdateSchedule updateSchedule;
    private final ScheduleMembers members;
    private final ScheduleCategoryOwnership categories;
    private final Clock clock;

    /**
     * 수정 뒤의 일정 그대로를 돌려준다 — 이 사람이 보는 모습(카테고리·알림)은 {@link ViewSchedule}이 입힌다.
     *
     * <p>보기만 가능한 사람이 함께 보는 값까지 바꾸려 하면 <b>아무것도 적지 않고</b> 403이다. 카테고리만 먼저 저장해 두면
     * 실패한 요청이 반쯤 반영된다.
     */
    /**
     * 앱이 자기가 본 버전을 실어 보낸 수정. 그 사이 누가 바꿨으면 <b>아무것도 적지 않고</b> 409다 — 앱은 먼저 바꾼 사람을
     * 보여 주고 새 값으로 다시 그린다. 버전이 비어 있으면(옛 앱) 지금처럼 나중 저장이 이긴다.
     *
     * <p>버전을 견준 뒤 저장하기까지의 좁은 틈은 저장소의 낙관적 잠금이 받는다(그때는 기존대로 충돌 재시도).
     *
     * @throws ScheduleChangedException 본 버전과 지금 버전이 다르다
     */
    public Schedule update(UUID userId, UUID scheduleId, ScheduleUpdate update, Long seenVersion) {
        if (seenVersion != null) {
            access.of(userId, scheduleId);
            long current = members.versionOf(scheduleId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
            if (current != seenVersion) {
                LastEdit lastEdit = members.lastEditOf(scheduleId).orElse(null);
                String name = lastEdit == null
                        ? null
                        : members.nicknamesOf(List.of(lastEdit.userId())).get(lastEdit.userId());
                throw new ScheduleChangedException(scheduleId, lastEdit, name);
            }
        }
        return update(userId, scheduleId, update);
    }

    public Schedule update(UUID userId, UUID scheduleId, ScheduleUpdate update) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            return updateAsOwner(userId, scheduleId, update);
        }
        Schedule before = schedules
                .findByIdAndUserId(scheduleId, granted.ownerId())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        ScheduleMember member =
                members.find(scheduleId, userId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        // 가린 칸은 이 사람의 앱이 모르는 칸이라 비워 보내거나 빈 글을 보낸다. 그대로 적으면 소유자의 메모가 지워진다.
        ScheduleUpdate shared = member.hidden().applyTo(SharedContent.sharedPartOf(update));
        boolean changesSharedContent = !SharedContent.same(before, before.applying(shared));
        if (changesSharedContent) {
            granted.requireEdit();
        }
        UUID categoryId = categoryAfter(userId, member, update);

        Schedule after = changesSharedContent ? updateSchedule.update(granted.ownerId(), scheduleId, shared) : before;
        List<Integer> reminders = update.reminderMinutesBeforeList() != null
                ? update.reminderMinutesBeforeList()
                : member.reminderMinutesBeforeList();
        if (!Objects.equals(categoryId, member.categoryId()) || !reminders.equals(member.reminderMinutesBeforeList())) {
            members.savePreferences(scheduleId, userId, categoryId, reminders);
        }
        if (!SharedContent.same(before, after)) {
            members.markEdited(scheduleId, userId, clock.instant());
        }
        return after;
    }

    /** 소유자는 지금 그대로다. 함께 보는 값이 바뀌었으면 마지막 수정을 적는다. */
    private Schedule updateAsOwner(UUID userId, UUID scheduleId, ScheduleUpdate update) {
        Schedule before = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        Schedule after = updateSchedule.update(userId, scheduleId, update);
        if (!SharedContent.same(before, after)) {
            members.markEdited(scheduleId, userId, clock.instant());
        }
        return after;
    }

    /** 멤버의 카테고리는 그 사람의 것이어야 한다. 비우라고 했으면 비우고, 주지 않았으면 그대로 둔다. */
    private UUID categoryAfter(UUID userId, ScheduleMember member, ScheduleUpdate update) {
        if (update.clearCategory()) {
            return null;
        }
        if (update.categoryId() != null) {
            categories.requireOwned(userId, update.categoryId());
            return update.categoryId();
        }
        return member.categoryId();
    }
}
