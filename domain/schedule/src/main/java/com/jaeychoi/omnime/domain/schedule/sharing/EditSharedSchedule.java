package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Clock;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;

import lombok.RequiredArgsConstructor;

/**
 * 함께 보는 값을 바꾸는 사용자 경로의 앞문. 편집할 수 있는 자리인지 보고, 기존 유스케이스를 <b>소유자 id로</b> 부르고,
 * 끝나면 마지막 수정을 적는다.
 *
 * <p>기존 유스케이스를 소유자 id로 부르는 이유는 그 안의 조회·잠금·버전 검사가 전부 소유자 기준으로 짜여 있어서다 —
 * 편집자의 수정도 소유자의 일정을 고치는 일이고, 그 길을 새로 만들면 잠금 규칙이 두 벌이 된다.
 *
 * <p>완료 체크·하위 작업 체크도 여기를 지나 "마지막 수정"이 된다 — 함께 보는 값이 바뀌면 전부 수정이다(결정).
 */
@RequiredArgsConstructor
public class EditSharedSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleMembers members;
    private final Clock clock;

    /** 바꾸고 결과를 돌려준다. {@code action}은 소유자 id를 받는다. */
    public <T> T edit(UUID userId, UUID scheduleId, Function<UUID, T> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        T result = action.apply(granted.ownerId());
        members.markEdited(scheduleId, userId, clock.instant());
        return result;
    }

    /** 돌려줄 것이 없는 바꾸기. 이름이 다른 이유는 람다가 두 모양 모두에 맞으면 어느 쪽인지 컴파일러가 고르지 못해서다. */
    public void run(UUID userId, UUID scheduleId, Consumer<UUID> action) {
        edit(userId, scheduleId, ownerId -> {
            action.accept(ownerId);
            return null;
        });
    }

    /**
     * 편집할 자리인지만 보고 수정 요청을 받는 읽기(나누기 미리보기)를 부른다. 마지막 수정을 적지 않는다. 함께하는 사람의
     * 요청에서는 그 사람의 칸(카테고리·알림·기기 캘린더 짝)을 뺀다 — 소유자의 일정에 대해 셈하기 때문이다.
     */
    public <T> T asEditor(
            UUID userId, UUID scheduleId, ScheduleUpdate update, BiFunction<UUID, ScheduleUpdate, T> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        return action.apply(granted.ownerId(), granted.isOwner() ? update : SharedContent.sharedPartOf(update));
    }

    /**
     * 계열을 나눈다. 뒷부분은 새 일정이 되므로 함께하는 사람을 그대로 옮긴다 — 편집자가 "이후 전부"를 바꿨다고 다른 사람
     * 달력에서 뒷부분이 사라지면 안 된다. 함께하는 사람의 요청에서는 그 사람의 칸을 뺀다.
     */
    public ScheduleSeriesSplits.Split splitSeries(
            UUID userId,
            UUID scheduleId,
            ScheduleUpdate update,
            BiFunction<UUID, ScheduleUpdate, ScheduleSeriesSplits.Split> split) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        ScheduleSeriesSplits.Split result =
                split.apply(granted.ownerId(), granted.isOwner() ? update : SharedContent.sharedPartOf(update));
        Schedule tail = result.next();
        if (!tail.id().equals(scheduleId)) {
            members.copyMembers(scheduleId, tail.id());
        }
        members.markEdited(scheduleId, userId, clock.instant());
        if (!tail.id().equals(scheduleId)) {
            members.markEdited(tail.id(), userId, clock.instant());
        }
        return result;
    }
}
