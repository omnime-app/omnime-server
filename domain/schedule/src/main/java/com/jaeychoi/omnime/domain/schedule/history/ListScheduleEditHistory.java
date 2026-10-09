package com.jaeychoi.omnime.domain.schedule.history;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 일정의 수정 기록을 새것부터 읽는다(기획 2026-10-09).
 *
 * <p><b>읽는 사람은 일정에 함께하는 사람이다</b> — 소유자(모임 일정은 만든 사람)와 멤버 줄이 있는 사람(공유 일정은 자리와 상관없이, 모임 일정은
 * 참여자). 모임 일정을 멤버 줄 없이 보는 사람(참여 요청을 받고 답하지 않은 사람·신청한 사람·보기만 하는 모임장)은 403
 * {@code SCHEDULE_PARTICIPANT_ONLY}이고, 그 밖의 사람은 일정 상세와 같이 404다.
 *
 * <p>소유자가 이 사람에게 가린 칸(메모·장소·하위 작업)의 변경은 빠진다 — {@link ScheduleEditEntry#seenWith}.
 *
 * <p><b>기록이 생기기 전에 만든 일정</b>은 기록이 한 줄도 없다. 그때 "마지막 수정"이 있으면 그것을 {@link ScheduleEditKind#LAST_EDIT} 한
 * 줄로 지어 낸다 — 앱은 기록 화면 하나로 그린다. 기록이 한 줄이라도 생기면 지어 내지 않는다.
 */
public class ListScheduleEditHistory {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = ListSchedules.MAX_LIMIT;

    private final ResolveScheduleAccess access;
    private final ScheduleMembers members;
    private final ScheduleEditHistory history;

    public ListScheduleEditHistory(ResolveScheduleAccess access, ScheduleMembers members, ScheduleEditHistory history) {
        this.access = access;
        this.members = members;
        this.history = history;
    }

    /**
     * @param cursor 앞 페이지가 준 커서. 비어 있으면 첫 페이지
     * @throws ScheduleNotFoundException 볼 수 없는 일정
     * @throws SchedulePermissionDeniedException 모임 일정을 참여하지 않고 보는 자리다
     */
    public CursorPage<ScheduleEditEntry> list(UUID userId, UUID scheduleId, String cursor, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidScheduleLimitException(limit);
        }
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isTeamVisitor()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId, SchedulePermissionDeniedException.Reason.PARTICIPANT_ONLY);
        }
        HiddenFields hidden = granted.isOwner()
                ? HiddenFields.none()
                : members.find(scheduleId, userId).map(ScheduleMember::hidden).orElse(HiddenFields.none());
        boolean firstPage = cursor == null || cursor.isBlank();
        ScheduleEditCursor before = firstPage ? null : ScheduleEditCursor.decode(cursor);

        // 가린 칸만 바꾼 줄은 빠지므로 한 페이지를 채울 때까지 더 읽는다.
        List<ScheduleEditEntry> visible = new ArrayList<>();
        boolean any = false;
        boolean more = true;
        ScheduleEditCursor next = before;
        while (visible.size() <= limit && more) {
            List<ScheduleEditEntry> read = history.newestFirst(scheduleId, next, limit + 1);
            any |= !read.isEmpty();
            more = read.size() == limit + 1;
            for (ScheduleEditEntry entry : read) {
                entry.seenWith(hidden).ifPresent(visible::add);
                next = ScheduleEditCursor.after(entry);
            }
        }
        if (firstPage && !any) {
            return new CursorPage<>(lastEditOf(scheduleId), null, false);
        }
        boolean hasNext = visible.size() > limit;
        List<ScheduleEditEntry> page = hasNext ? visible.subList(0, limit) : visible;
        String nextCursor =
                hasNext ? ScheduleEditCursor.after(page.get(page.size() - 1)).encode() : null;
        return new CursorPage<>(page, nextCursor, hasNext);
    }

    private List<ScheduleEditEntry> lastEditOf(UUID scheduleId) {
        return members.lastEditOf(scheduleId)
                .map(last -> List.of(new ScheduleEditEntry(
                        null, scheduleId, last.userId(), ScheduleEditKind.LAST_EDIT, last.at(), List.of())))
                .orElse(List.of());
    }
}
