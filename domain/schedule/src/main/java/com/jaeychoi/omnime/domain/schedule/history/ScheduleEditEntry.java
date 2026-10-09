package com.jaeychoi.omnime.domain.schedule.history;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 수정 기록 한 줄 — 누가, 언제, 무엇을 무엇에서 무엇으로. 저장한 수정 하나가 한 줄이다.
 *
 * @param editorId 바꾼 사람. 탈퇴해도 줄은 남는다
 * @param changes 바뀐 칸. 만든 줄과 지어낸 마지막 수정은 비어 있다
 */
public record ScheduleEditEntry(
        UUID id, UUID scheduleId, UUID editorId, ScheduleEditKind kind, Instant at, List<ScheduleEditChange> changes) {

    public ScheduleEditEntry {
        changes = List.copyOf(changes);
        if (kind == ScheduleEditKind.EDITED && changes.isEmpty()) {
            throw new IllegalArgumentException("an edit entry needs at least one change");
        }
    }

    public static ScheduleEditEntry created(UUID scheduleId, UUID creatorId, Instant at) {
        return new ScheduleEditEntry(UuidV7.generate(), scheduleId, creatorId, ScheduleEditKind.CREATED, at, List.of());
    }

    public static ScheduleEditEntry edited(
            UUID scheduleId, UUID editorId, Instant at, List<ScheduleEditChange> changes) {
        return new ScheduleEditEntry(UuidV7.generate(), scheduleId, editorId, ScheduleEditKind.EDITED, at, changes);
    }

    /**
     * 이 사람에게 보이는 모습. 가린 칸(메모·장소·하위 작업)의 변경은 빼고, 회차 예외에서는 장소를 뺀다. 가린 칸만 바꾼 수정이면 줄째로
     * 없다 — "무언가 바꿨다"만 남은 줄은 가린 칸이 있다는 것을 드러낸다.
     */
    public Optional<ScheduleEditEntry> seenWith(HiddenFields hidden) {
        if (hidden.isEmpty() || kind != ScheduleEditKind.EDITED) {
            return Optional.of(this);
        }
        List<ScheduleEditChange> visible = changes.stream()
                .filter(change -> !hides(hidden, change.field()))
                .map(change -> change.field() == ScheduleEditField.OCCURRENCE && hidden.hides(HiddenField.LOCATION)
                        ? new ScheduleEditChange(
                                change.field(), withoutLocation(change.before()), withoutLocation(change.after()))
                        : change)
                .filter(change -> !(change.field() == ScheduleEditField.OCCURRENCE
                        && Objects.equals(change.before(), change.after())))
                .toList();
        if (visible.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ScheduleEditEntry(id, scheduleId, editorId, kind, at, visible));
    }

    private static boolean hides(HiddenFields hidden, ScheduleEditField field) {
        return switch (field) {
            case NOTES -> hidden.hides(HiddenField.MEMO);
            case LOCATION -> hidden.hides(HiddenField.LOCATION);
            case STEPS -> hidden.hides(HiddenField.STEPS);
            default -> false;
        };
    }

    private static ScheduleEditValue withoutLocation(ScheduleEditValue value) {
        return value == null ? null : value.withoutLocation();
    }
}
