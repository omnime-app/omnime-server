package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.ScheduleConflictApiSpec;
import com.jaeychoi.omnime.domain.schedule.conflict.ConflictSummary;
import com.jaeychoi.omnime.domain.schedule.conflict.ConflictTimeSpec;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.conflict.ScheduleConflict;
import com.jaeychoi.omnime.domain.schedule.conflict.ScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 겹치는 내 일정 — 시간만 보내면 그 시간에 이미 있는 내 일정을 돌려준다. 만들기 화면(아직 없는 일정)·다시 묻기(바뀐 시간)·요청 상세가 모두
 * 이것 하나를 쓴다. 규칙은 {@link FindScheduleConflicts}에 있다.
 */
@RequiredArgsConstructor
@RestController
public class ScheduleConflictController implements ScheduleConflictApiSpec {

    private final FindScheduleConflicts findScheduleConflicts;
    private final GetUserProfile getUserProfile;

    @Override
    @PostMapping("/v1/me/schedule-conflicts")
    public ScheduleConflictsResponse find(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ScheduleConflictsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = getUserProfile.byId(userId).user().timezone();
        ScheduleConflicts found =
                findScheduleConflicts.find(userId, request.toTimeSpec(zone), request.excludeScheduleId(), zone);
        return ScheduleConflictsResponse.from(found);
    }

    /**
     * 확인할 시간. 칸은 일정 만들기의 시간 칸과 같다.
     *
     * @param timezone 하루 종일을 날로 셀 시간대. 없으면 사용자 프로필의 시간대다
     * @param excludeScheduleId 확인하는 그 일정 자신(다시 묻기·요청 상세). 겹침에서 뺀다
     */
    public record ScheduleConflictsRequest(
            @NotNull OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            ScheduleRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            UUID excludeScheduleId) {

        ConflictTimeSpec toTimeSpec(ZoneId profileZone) {
            return new ConflictTimeSpec(
                    startAt,
                    endAt,
                    allDay,
                    recurrence,
                    recurrenceWeekdays,
                    recurrenceEndAt,
                    timezone == null || timezone.isBlank() ? profileZone.getId() : timezone);
        }
    }

    /**
     * @param checkedUntil 실제로 확인한 끝 — 반복이면 반복 끝과 앞으로 92일 중 이른 때, 반복하지 않으면 그 시간의 끝
     * @param truncated 50개가 넘어 잘랐다
     */
    public record ScheduleConflictsResponse(
            List<ScheduleConflictResponse> conflicts, OffsetDateTime checkedUntil, boolean truncated) {

        static ScheduleConflictsResponse from(ScheduleConflicts found) {
            return new ScheduleConflictsResponse(
                    found.conflicts().stream()
                            .map(ScheduleConflictResponse::from)
                            .toList(),
                    found.checkedUntil(),
                    found.truncated());
        }
    }

    /**
     * 겹치는 내 일정의 회차 하나.
     *
     * @param at 확인하는 시간의 어느 회차와 겹쳤나 — 그 회차가 시작하는 날(사용자 시간대)
     * @param overlapMinutes 겹친 분. 한쪽이 길이 없는 순간이면 0
     */
    public record ScheduleConflictResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            LocalDate at,
            long overlapMinutes) {

        static ScheduleConflictResponse from(ScheduleConflict conflict) {
            return new ScheduleConflictResponse(
                    conflict.scheduleId(),
                    conflict.title(),
                    conflict.startAt(),
                    conflict.endAt(),
                    conflict.allDay(),
                    conflict.at(),
                    conflict.overlapMinutes());
        }
    }

    /**
     * 목록 한 줄에 싣는 겹침 — 수와 가장 이른 것. 수가 0이면 확인했고 없다는 뜻이다(확인하지 않는 줄에는 이 칸이 null이다).
     *
     * @param first 가장 이른 겹침. 수가 0이면 null
     */
    public record ConflictSummaryResponse(int count, ConflictFirstResponse first) {

        static ConflictSummaryResponse from(ConflictSummary summary) {
            if (summary == null) {
                return null;
            }
            return new ConflictSummaryResponse(
                    summary.count(),
                    summary.first()
                            .map(conflict -> new ConflictFirstResponse(
                                    conflict.title(), conflict.startAt(), conflict.endAt(), conflict.allDay()))
                            .orElse(null));
        }
    }

    public record ConflictFirstResponse(String title, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {}
}
