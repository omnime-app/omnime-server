package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;

import lombok.RequiredArgsConstructor;

/**
 * 함께 보는 값을 바꾸는 사용자 경로의 앞문. 편집할 수 있는 자리인지 보고, 기존 유스케이스를 <b>소유자 id로</b> 부르고,
 * 끝나면 마지막 수정을 적는다.
 *
 * <p>기존 유스케이스를 소유자 id로 부르는 이유는 그 안의 조회·잠금·버전 검사가 전부 소유자 기준으로 짜여 있어서다 —
 * 편집자의 수정도 소유자의 일정을 고치는 일이고, 그 길을 새로 만들면 잠금 규칙이 두 벌이 된다.
 *
 * <p>완료 체크·하위 작업 체크도 여기를 지나 "마지막 수정"이 된다 — 함께 보는 값이 바뀌면 전부 수정이다(결정). 체크는
 * {@link #check}·{@link #checkStep}으로 들어와 체크만 가능한 자리(CHECKER)에도 열린다.
 *
 * <p>하위 작업을 가린 사람은 하위 작업을 바꾸지도 체크하지도 못한다({@code HIDDEN_FIELD}) — 보이지 않는 줄을 통째로 바꾸면
 * 소유자의 목록이 지워지고, 응답에 목록이 실려 나간다.
 */
@RequiredArgsConstructor
public class EditSharedSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleMembers members;
    private final Clock clock;
    /** 모임 일정의 모임 칸·응답 줄 — 계열을 나누면 뒷부분으로 옮겨 간다. */
    private final TeamScheduleRecords teamRecords;
    /** 모임 일정이면 고친 뒤 다시 묻기를 건다(설계 7절). */
    private final TeamScheduleChanges teamChanges;
    /** 수정 기록. 체크는 기록하지 않는다 — {@link #check}·{@link #checkStep}은 지나지 않는다. */
    private final RecordScheduleEdit edits;

    /** 모임 일정을 모르는 조립. */
    public EditSharedSchedule(ResolveScheduleAccess access, ScheduleMembers members, Clock clock) {
        this(access, members, clock, TeamScheduleRecords.NONE, TeamScheduleChanges.none());
    }

    /** 수정 기록을 모르는 조립. */
    public EditSharedSchedule(
            ResolveScheduleAccess access,
            ScheduleMembers members,
            Clock clock,
            TeamScheduleRecords teamRecords,
            TeamScheduleChanges teamChanges) {
        this(access, members, clock, teamRecords, teamChanges, RecordScheduleEdit.none());
    }

    /** 바꾸고 결과를 돌려준다. {@code action}은 소유자 id를 받는다. */
    public <T> T edit(UUID userId, UUID scheduleId, Function<UUID, T> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        T result = edits.around(userId, scheduleId, granted.ownerId(), () -> action.apply(granted.ownerId()));
        members.markEdited(scheduleId, userId, clock.instant());
        return result;
    }

    /** 완료 체크·되돌리기. 체크만 가능한 자리도 된다. */
    public void check(UUID userId, UUID scheduleId, Consumer<UUID> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireCheck();
        action.accept(granted.ownerId());
        members.markEdited(scheduleId, userId, clock.instant());
    }

    /** 하위 작업 하나의 체크. 체크만 가능한 자리도 되지만 하위 작업을 가린 사람은 안 된다. */
    public void checkStep(UUID userId, UUID scheduleId, Consumer<UUID> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireCheck();
        hiddenFor(userId, granted).requireStepsVisible(scheduleId);
        action.accept(granted.ownerId());
        members.markEdited(scheduleId, userId, clock.instant());
    }

    /** 하위 작업 목록을 바꾼다. 편집할 수 있어야 하고, 하위 작업을 가린 사람은 안 된다. */
    public <T> T editSteps(UUID userId, UUID scheduleId, Function<UUID, T> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        hiddenFor(userId, granted).requireStepsVisible(scheduleId);
        T result = edits.around(userId, scheduleId, granted.ownerId(), () -> action.apply(granted.ownerId()));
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
     * 회차 하나를 바꾼다 — "이 회차만" 바꾸기·지우기·원래대로. 바꾼 뒤 모임 일정이면 그 회차의 다시 묻기를 건다(지웠으면 그 회차의
     * 기다리는 다시 묻기를 닫는다). {@code action}은 소유자 id를 받아 쓴 결과를 돌려준다.
     *
     * @param zone 회차의 날을 세는 시간대 — 고치는 사람의 것
     */
    public ScheduleOccurrenceOverrides.Written editOccurrence(
            UUID userId,
            UUID scheduleId,
            LocalDate date,
            ZoneId zone,
            Function<UUID, ScheduleOccurrenceOverrides.Written> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        ScheduleOccurrenceOverrides.Written written = action.apply(granted.ownerId());
        members.markEdited(scheduleId, userId, clock.instant());
        edits.occurrenceChanged(
                userId,
                scheduleId,
                date,
                written.previous(),
                written.overrides().on(date));
        if (granted.teamPlace().isPresent()) {
            teamChanges.occurrenceChanged(userId, written, date, zone);
        }
        return written;
    }

    /**
     * 편집할 자리인지만 보고 수정 요청을 받는 읽기(나누기 미리보기)를 부른다. 마지막 수정을 적지 않는다. 함께하는 사람의
     * 요청에서는 그 사람의 칸(카테고리·알림·기기 캘린더 짝)을 뺀다 — 소유자의 일정에 대해 셈하기 때문이다.
     */
    public <T> T asEditor(
            UUID userId, UUID scheduleId, ScheduleUpdate update, BiFunction<UUID, ScheduleUpdate, T> action) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        return action.apply(granted.ownerId(), memberPartOf(userId, granted, update));
    }

    /**
     * 계열을 나눈다. 뒷부분은 새 일정이 되므로 함께하는 사람을 그대로 옮긴다(가린 칸도). 모임 일정이면 모임 칸·요청·신청을 복사하고
     * 뒷부분 회차의 기다리는 다시 묻기·회차별 빠짐을 옮긴 뒤, 뒷부분의 바뀐 날짜·시간으로 다시 묻는다. 옮기는 까닭은 편집자가 "이후 전부"를 바꿨다고
     * 다른 사람 달력에서 뒷부분이 사라지면 안 된다. 함께하는 사람의 요청에서는 그 사람의 칸과 그 사람에게 가린 칸을 뺀다.
     */
    public ScheduleSeriesSplits.Split splitSeries(
            UUID userId,
            UUID scheduleId,
            ScheduleUpdate update,
            BiFunction<UUID, ScheduleUpdate, ScheduleSeriesSplits.Split> split) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireEdit();
        ScheduleUpdate part = memberPartOf(userId, granted, update);
        ScheduleSeriesSplits.Split result =
                edits.split(userId, scheduleId, granted.ownerId(), () -> split.apply(granted.ownerId(), part));
        Schedule tail = result.next();
        boolean team = granted.teamPlace().isPresent();
        if (!tail.id().equals(scheduleId)) {
            members.copyMembers(scheduleId, tail.id());
            if (team) {
                teamRecords.splitOff(scheduleId, tail.id(), result.from());
            }
        }
        members.markEdited(scheduleId, userId, clock.instant());
        if (!tail.id().equals(scheduleId)) {
            members.markEdited(tail.id(), userId, clock.instant());
        }
        if (team) {
            // 뒷부분을 고친 것이다 — 고치지 않았으면 가졌을 모습과 견준다. 첫 회차에서 나눴으면 계열 자체를 고친 것과 같다.
            teamChanges.seriesChanged(userId, result.unchanged(), tail);
        }
        return result;
    }

    /** 이 사람에게 가린 칸. 소유자는 비어 있다. 회차 편집의 응답이 거를 때 쓴다. */
    public HiddenFields hiddenFor(UUID userId, UUID scheduleId) {
        return hiddenFor(userId, access.of(userId, scheduleId));
    }

    private HiddenFields hiddenFor(UUID userId, ScheduleAccess granted) {
        if (granted.isOwner()) {
            return HiddenFields.none();
        }
        return members.find(granted.scheduleId(), userId)
                .map(ScheduleMember::hidden)
                .orElse(HiddenFields.none());
    }

    /**
     * 함께하는 사람의 수정에서 그 사람의 칸(카테고리·알림·기기 캘린더 짝)과 그 사람에게 가린 칸을 뺀다. 모임 일정이면 누구의 수정이든
     * 종류·색을 뺀다.
     */
    private ScheduleUpdate memberPartOf(UUID userId, ScheduleAccess granted, ScheduleUpdate update) {
        // 모임 일정에는 종류가 없고 색은 모임 색이다 — 주인이 보내도 적지 않는다.
        ScheduleUpdate writable = granted.teamPlace().isPresent() ? update.forTeamSchedule() : update;
        if (granted.isOwner()) {
            return writable;
        }
        return hiddenFor(userId, granted).applyTo(SharedContent.sharedPartOf(writable));
    }
}
