package com.jaeychoi.omnime.app.api.config;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendarimport.ImportOrigin;
import com.jaeychoi.omnime.domain.integration.calendarimport.ImportedEventWriter;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.usecase.SyncImportedSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 가져온 외부 이벤트를 우리 일정으로 옮긴다. {@code domain:integration}과 {@code domain:schedule}을 함께
 * 아는 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>일정의 원본({@code ScheduleOrigin})에는 어느 캘린더의 어느 이벤트인지를 싣는다 — 제공자 키, 캘린더 주소, 캘린더 이름,
 * 이벤트 주소(CalDAV 리소스 href). 저장소는 이것을 출처 칸이 아니라 캘린더 이음에 적고 거기서 다시 읽는다. 앱은 이것으로
 * "네이버 예약에서 가져옴"을 그리고, 동기화는 대응표가 없을 때 이것으로 일정을 다시 찾는다.
 *
 * <p>원본이 비워 둔 칸은 여기서 메운다. 제목이 없으면 캘린더 이름을, 알아볼 수 없는 시간대면
 * {@code fallbackZone}을 쓴다. 일정 모델이 거절할 값을 그대로 넘기면 예약 하나 때문에 그 계정의 동기화가
 * 매번 같은 자리에서 멈춘다.
 *
 * <p>메모는 요금제 한도와 상관없이 받는다 — 앱의 캘린더 동기화와 같다. 저장 상한({@link ScheduleNotes#MAX_STORED_LENGTH})만
 * 넘으면 앞에서부터 그만큼 남긴다.
 */
@RequiredArgsConstructor
final class ImportedScheduleWriter implements ImportedEventWriter {

    /** {@code schedules.title}의 폭({@code VARCHAR(255)}). */
    private static final int MAX_TITLE_LENGTH = 255;

    private final SyncImportedSchedules schedules;
    private final ZoneId fallbackZone;

    @Override
    public UUID create(UUID userId, RemoteEvent event, ImportOrigin origin) {
        ScheduleOrigin scheduleOrigin =
                new ScheduleOrigin(origin.providerKey(), origin.calendarUrl(), origin.calendarName(), event.id());
        return schedules
                .create(userId, content(event, origin.calendarName()), scheduleOrigin)
                .id();
    }

    @Override
    public Optional<UUID> update(UUID userId, UUID scheduleId, RemoteEvent event, ImportOrigin origin) {
        return schedules
                .update(userId, scheduleId, content(event, origin.calendarName()))
                .map(Schedule::id);
    }

    @Override
    public void delete(UUID userId, UUID scheduleId) {
        schedules.delete(userId, scheduleId);
    }

    @Override
    public void deleteAll(UUID userId, String providerKey) {
        schedules.deleteAll(userId, providerKey);
    }

    private ImportedScheduleContent content(RemoteEvent event, String calendarName) {
        return new ImportedScheduleContent(
                title(event.title(), calendarName),
                ScheduleNotes.capped(event.description()),
                event.startAt(),
                event.endAt(),
                event.allDay(),
                zone(event.timezone()),
                event.location());
    }

    private static String title(String title, String calendarName) {
        String chosen = title != null && !title.isBlank()
                ? title.strip()
                : calendarName != null && !calendarName.isBlank() ? calendarName : "예약";
        return chosen.length() > MAX_TITLE_LENGTH ? chosen.substring(0, MAX_TITLE_LENGTH) : chosen;
    }

    private String zone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return fallbackZone.getId();
        }
        try {
            return ZoneId.of(timezone).getId();
        } catch (DateTimeException e) {
            return fallbackZone.getId();
        }
    }
}
