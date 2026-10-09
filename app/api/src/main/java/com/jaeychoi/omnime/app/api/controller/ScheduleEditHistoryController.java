package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.ScheduleEditHistoryApiSpec;
import com.jaeychoi.omnime.domain.schedule.history.ListScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditValue;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 일정의 수정 기록(기획 2026-10-09) — 누가, 언제, 무엇을 무엇에서 무엇으로. 읽는 규칙은 {@link ListScheduleEditHistory}에 있다.
 *
 * <p>고친 사람의 이름·사진은 다른 사람 줄처럼 차단으로 가린다({@link PeopleLens}) — 내가 차단한 사람은 {@code blocked: true}에 이름·사진이
 * 비고, 나를 차단한 사람은 이름·사진만 빈다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedules")
public class ScheduleEditHistoryController implements ScheduleEditHistoryApiSpec {

    private final ListScheduleEditHistory listScheduleEditHistory;
    private final ScheduleMembers members;
    private final PeoplePhotos photos;
    private final BlockLenses lenses;

    @Override
    @GetMapping("/{id}/edit-history")
    public ScheduleEditHistoryResponse editHistory(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<ScheduleEditEntry> page = listScheduleEditHistory.list(userId, id, cursor, limit);
        Set<UUID> editors =
                page.content().stream().map(ScheduleEditEntry::editorId).collect(Collectors.toSet());
        Map<UUID, String> names = editors.isEmpty() ? Map.of() : members.nicknamesOf(editors);
        Map<UUID, String> photoUrls = photos.of(editors);
        PeopleLens lens = lenses.of(userId);
        List<EditEntryResponse> entries = page.content().stream()
                .map(entry -> EditEntryResponse.from(entry, userId, names, photoUrls, lens))
                .toList();
        return new ScheduleEditHistoryResponse(entries, page.nextCursor(), page.hasNext());
    }

    /** 새것부터. {@code nextCursor}를 다음 요청의 {@code cursor}로 보내면 그다음 페이지다. */
    public record ScheduleEditHistoryResponse(List<EditEntryResponse> content, String nextCursor, boolean hasNext) {}

    /**
     * 기록 한 줄.
     *
     * @param id 기록 id. {@code LAST_EDIT}(기록이 생기기 전 일정의 마지막 수정을 지어 낸 줄)는 null이다
     * @param kind {@code CREATED}(만들었다) · {@code EDITED}(바꿨다) · {@code LAST_EDIT}(무엇을 바꿨는지 모르는 옛 마지막 수정)
     * @param changes 바뀐 칸. {@code EDITED}만 하나 이상이다
     */
    public record EditEntryResponse(
            UUID id, String kind, OffsetDateTime at, EditorResponse editor, List<EditChangeResponse> changes) {

        static EditEntryResponse from(
                ScheduleEditEntry entry,
                UUID viewer,
                Map<UUID, String> names,
                Map<UUID, String> photoUrls,
                PeopleLens lens) {
            UUID editorId = entry.editorId();
            return new EditEntryResponse(
                    entry.id(),
                    entry.kind().name(),
                    entry.at().atOffset(ZoneOffset.UTC),
                    new EditorResponse(
                            editorId,
                            lens.name(editorId, names.get(editorId)),
                            lens.photo(editorId, PeoplePhotos.urlOf(photoUrls, editorId)),
                            editorId.equals(viewer),
                            lens.blocked(editorId)),
                    entry.changes().stream().map(EditChangeResponse::from).toList());
        }
    }

    /**
     * 고친 사람. 탈퇴했거나 나를 차단한 사람은 이름·사진이 비어 있고, 내가 차단한 사람은 {@code blocked: true}에 이름·사진이 비어 있다.
     */
    public record EditorResponse(UUID userId, String name, String photoUrl, boolean isMe, boolean blocked) {}

    /**
     * 바뀐 칸 하나. {@code field}마다 {@code before}·{@code after}에 쓰는 칸이 다르다:
     *
     * <ul>
     *   <li>{@code TITLE} — {@code title}
     *   <li>{@code TIME} — {@code startAt}·{@code endAt}·{@code allDay}·{@code timezone}
     *   <li>{@code LOCATION} — {@code location}. 장소가 없었으면·없어졌으면 값 자체가 null
     *   <li>{@code NOTES}·{@code COURSE} — 바뀌었다는 것만. 앞뒤 모두 null(메모 글은 남기지 않는다)
     *   <li>{@code RECURRENCE} — {@code recurrence}(NONE·DAILY·WEEKLY·MONTHLY·YEARLY)·{@code recurrenceWeekdays}(1=월~7=일)·{@code
     *       recurrenceEndAt}
     *   <li>{@code CATEGORY_TYPE} — {@code categoryType}. 종류가 없었으면·없어졌으면 값 자체가 null
     *   <li>{@code STEPS} — {@code stepTitles}(차례대로). 앞뒤를 견주면 더함·뺌·이름 바꿈이 보인다
     *   <li>{@code OCCURRENCE} — 한 회차만 바꿨다. {@code occurrenceDate}(원래 날짜)와 그 회차의 예외({@code cancelled}·{@code
     *       startAt}·{@code endAt}·{@code allDay}·{@code title}·{@code location}). 예외 칸이 모두 비면 계열 그대로다
     *   <li>{@code PARTICIPANTS_CAN_EDIT} — 모임 일정의 "참여자도 수정할 수 있어요". {@code participantsCanEdit}
     * </ul>
     *
     * <p>앱이 모르는 {@code field}는 건너뛴다 — 칸은 앞으로 늘어난다.
     */
    public record EditChangeResponse(String field, EditValueResponse before, EditValueResponse after) {

        static EditChangeResponse from(ScheduleEditChange change) {
            return new EditChangeResponse(
                    change.field().name(),
                    EditValueResponse.from(change.before()),
                    EditValueResponse.from(change.after()));
        }
    }

    /** 바뀐 칸의 앞 또는 뒤 값. 칸마다 쓰는 자리만 차 있다 — {@link EditChangeResponse}. */
    public record EditValueResponse(
            String title,
            String location,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            String categoryType,
            List<String> stepTitles,
            LocalDate occurrenceDate,
            Boolean cancelled,
            Boolean participantsCanEdit) {

        static EditValueResponse from(ScheduleEditValue value) {
            if (value == null) {
                return null;
            }
            return new EditValueResponse(
                    value.title(),
                    value.location(),
                    value.startAt(),
                    value.endAt(),
                    value.allDay(),
                    value.timezone(),
                    value.recurrence(),
                    value.recurrenceWeekdays(),
                    value.recurrenceEndAt(),
                    value.categoryType(),
                    value.stepTitles(),
                    value.occurrenceDate(),
                    value.cancelled(),
                    value.participantsCanEdit());
        }
    }
}
