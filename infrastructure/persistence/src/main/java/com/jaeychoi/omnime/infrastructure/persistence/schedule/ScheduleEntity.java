package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.Formula;
import org.hibernate.annotations.SQLRestriction;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * {@code recurrence_rule}에는 {@link ScheduleRecurrence} 이름을 그대로 담는다. 회차로 펼치는 일은
 * 클라이언트가 하므로 계열은 언제나 한 행이다. V9 이전 행은 값이 없어 {@code NONE}으로 읽는다.
 *
 * <p>{@code version}이 있는 이유는 이 행이 <b>읽고 고쳐 쓰는</b> 대상이기 때문이다. 부분 수정은
 * 바꾸지 않는 필드를 알아야 해서 한 문장으로 줄일 수 없고, 그러면 두 요청이 각자 읽은 옛 값으로 서로를
 * 덮어쓴다. 버전이 붙으면 UPDATE가 "내가 읽은 그 버전"에만 닿아, 진 쪽은 조용히 사라지는 대신
 * 낙관적 잠금 실패로 드러난다.
 *
 * <p><b>{@code long}(원시형)인 것에 뜻이 있다.</b> Spring Data는 버전이 박싱 타입이면 그 값이
 * {@code null}인지로 신규 여부를 판단하는데, 이 엔티티의 id는 애플리케이션이 만들어 넣는 UUIDv7이라
 * 그 판단이 어긋난다. 원시형이면 판단이 id 기준 그대로 남는다.
 *
 * <p><b>지운 일정({@code deleted_at})은 이 엔티티로 보이지 않는다</b>({@link SQLRestriction}) — 엔티티 읽기와 JPQL이 모두 거른다.
 * 지움 칸은 {@code deleted_at}만 읽기 전용으로 매핑한다: 쓰는 일은 {@link ScheduleDeletionSql}만 한다. 손으로 쓴 SQL은 스스로 거른다(시험
 * {@code ScheduleSqlFiltersDeletedTest}가 지킨다).
 */
@Entity
@Table(name = "schedules")
@SQLRestriction("deleted_at IS NULL")
class ScheduleEntity {

    /** 기기 연결의 이어진 이음 하나에서 칸 하나를 읽는 하위 조회. 연결이 여럿이어도 같은 하나를 고른다. */
    private static final String DEVICE_PAIR = "(SELECT ";

    private static final String DEVICE_PAIR_FROM =
            " FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id"
                    + " WHERE l.schedule_id = id AND c.reader = 'DEVICE' AND l.state = 'LINKED'"
                    + " ORDER BY l.created_at, l.id LIMIT 1)";

    /**
     * 서버가 가져온 일정(출처 CALENDAR)의 이음 하나에서 칸 하나를 읽는 하위 조회. 다른 출처의 행에서는 하위 조회를 돌리지 않는다
     * — 대부분의 일정은 가져온 것이 아니다.
     */
    private static final String SERVER_LINK = "(CASE WHEN source = 'CALENDAR' THEN (SELECT ";

    private static final String SERVER_LINK_FROM =
            " FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id"
                    + " WHERE l.schedule_id = id AND c.reader = 'SERVER' AND l.state = 'LINKED'"
                    + " ORDER BY l.created_at, l.id LIMIT 1) END)";

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /**
     * 잠근 제목·설명·장소. <b>평문 칸은 없다</b> — 옮기기가 끝나 지웠다.
     *
     * <p>타입이 {@link SealedText}인 것은 <b>여기에 질의를 걸 수 없게</b> 하려는 것이다. 같은 글도
     * 잠글 때마다 암호문이 달라 {@code LIKE}는 물론 {@code =}도 맞지 않는데, {@code String}으로 두면
     * 그런 질의가 에러 없이 조용히 0건을 돌려준다 — 가장 나쁜 실패 모양이다. 찾는 일은 SQL이 날짜와
     * 종류로 좁힌 뒤 <b>푼 다음</b> 한다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "title_enc")
    private SealedText titleEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "description_enc")
    private SealedText descriptionEnc;

    @Column(name = "start_at", nullable = false)
    private OffsetDateTime startAt;

    @Column(name = "end_at")
    private OffsetDateTime endAt;

    @Column(name = "all_day", nullable = false)
    private boolean allDay;

    @Column(nullable = false)
    private String timezone;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "location_enc")
    private SealedText locationEnc;

    private String color;

    @Column(nullable = false)
    private String source;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "interpretation_id")
    private UUID interpretationId;

    /**
     * 메신저 출처(어느 대화의 어느 메시지). <b>메신저 전용이다</b> — 서버가 가져온 일정(출처 CALENDAR)은 이 칸들을 비워 두고, 어느
     * 캘린더의 어느 이벤트인지는 캘린더 이음에서 읽는다({@link #importedProvider}). 예전에는 네이버 예약이 이 칸을 빌려 썼다.
     */
    @Column(name = "source_platform")
    private String sourcePlatform;

    /** 제공자 안에서 변하지 않는 방 식별자. 판정은 이름이 아니라 이 값으로 맞댄다. */
    @Column(name = "source_room_id")
    private String sourceRoomId;

    /** 사용자에게 보여 주는 방 이름. 바뀌고 겹치므로 화면 밖에서는 쓰지 않는다. */
    @Column(name = "source_channel_name")
    private String sourceChannelName;

    @Column(name = "source_external_message_id")
    private String sourceExternalMessageId;

    /**
     * 기기 캘린더(아이폰)와의 짝. 이 행의 칸이 아니라 {@code calendar_event_links}(기기 연결의 이어진 이음)에서 읽고, 쓰는 일은
     * 저장소가 이 엔티티를 저장한 뒤 이음 표에 한다({@link ScheduleDevicePairs}) — 읽기 전용이다. 같은 트랜잭션에서 방금 쓴 짝은
     * {@link #rememberPair}로 이 인스턴스에도 얹는다(하위 조회는 읽을 때 한 번 계산된다).
     */
    @Formula(DEVICE_PAIR + "c.provider_key" + DEVICE_PAIR_FROM)
    private String externalCalendarProvider;

    @Formula(DEVICE_PAIR + "l.external_event_id" + DEVICE_PAIR_FROM)
    private String externalCalendarEventId;

    /** 짝이 외부 원본을 가져온 사본의 것인가. 짝이 없으면 비어 있고 거짓으로 읽는다({@code ExternalCalendarLink}). */
    @Formula(DEVICE_PAIR + "l.origin = 'IMPORTED'" + DEVICE_PAIR_FROM)
    private Boolean externalCalendarImported;

    /**
     * 서버가 가져온 일정의 원본 — 제공자 키·캘린더 주소·캘린더 이름·이벤트 id. 이음({@code calendar_event_links}, 서버 연결의
     * 이어진 행)에서 읽는 읽기 전용 칸이고, 쓰는 일은 저장소가 일정을 만들 때 이음 표에 한다({@link ScheduleImportLinks}). 방금 쓴
     * 이음은 {@link #rememberImport}로 얹는다.
     */
    @Formula(SERVER_LINK + "c.provider_key" + SERVER_LINK_FROM)
    private String importedProvider;

    @Formula(SERVER_LINK + "l.external_calendar_id" + SERVER_LINK_FROM)
    private String importedCalendarId;

    @Formula(SERVER_LINK
            + "(SELECT k.name FROM calendar_connection_calendars k WHERE k.connection_id = l.connection_id"
            + " AND k.external_calendar_id = l.external_calendar_id)"
            + SERVER_LINK_FROM)
    private String importedCalendarName;

    @Formula(SERVER_LINK + "l.external_event_id" + SERVER_LINK_FROM)
    private String importedEventId;

    /**
     * 고칠 수 없는 일정(서버가 한 방향으로 가져온 네이버 예약 등). 가져올 때 정해지고 바뀌지 않는다. 거르는 질의(AI 대상 찾기)가
     * 쓴다.
     */
    @Column(name = "read_only", nullable = false)
    private boolean readOnly;

    @Column(nullable = false)
    private String status;

    @Column(name = "recurrence_rule")
    private String recurrenceRule;

    /// 쉼표로 이은 요일(`1,3`). 조건으로 삼지 않는 값이라 배열 타입을 들이지 않는다.
    @Column(name = "recurrence_weekdays")
    private String recurrenceWeekdays;

    @Column(name = "recurrence_end_at")
    private OffsetDateTime recurrenceEndAt;

    /// "해마다" 기념일의 처음 해. 비어 있으면 몇 번째인지 세지 않고 D-수만 보인다.
    @Column(name = "anniversary_since_year")
    private Integer anniversarySinceYear;

    /// "며칠째" 기념일의 회차들(`100,200,1000`). 같은 간격이 아니라 반복 규칙으로 담기지 않는다.
    @Column(name = "milestone_days")
    private String milestoneDays;

    /**
     * 모임이 삭제 대기에 들어간 때(모임 일정만). 목록 쿼리가 이것으로 거른다 — 채워져 있으면 모두의 캘린더·목록에서 빠진다.
     * <b>읽기만 한다</b>: 일정 모델은 모임 칸을 싣지 않아, 쓰게 두면 고치기마다 이 칸이 비워진다. 적는 일은 모임 일정 기록이 SQL로
     * 한다.
     */
    @Column(name = "team_hidden_at", insertable = false, updatable = false)
    private OffsetDateTime teamHiddenAt;

    /**
     * 근무표가 만든 근무면 그 근무표. 읽기 전용이다 — 모임 칸처럼 모임 일정 기록({@code JdbcTeamScheduleRecords})이 적고, 엔티티는 AI 대상
     * 찾기가 근무를 거르는 데만 읽는다(근무는 근무표에서만 바뀐다).
     */
    @Column(name = "roster_id", insertable = false, updatable = false)
    private UUID rosterId;

    /**
     * 개인 근무(근무 종류의 일정)면 넣을 때 고른 근무 시간대와 그때의 약칭·이름·색, 그리고 근무 날. 시간대를 지우면 DB가 id만
     * 비운다(SET NULL). 근무 날은 도메인이 시작 시각으로 센 값이다 — 같은 날 같은 시간대 유니크({@code ux_schedules_shift_day})의
     * 재료다.
     */
    @Column(name = "shift_type_id")
    private UUID shiftTypeId;

    @Column(name = "shift_code")
    private String shiftCode;

    @Column(name = "shift_name")
    private String shiftName;

    @Column(name = "shift_color")
    private String shiftColor;

    @Column(name = "shift_date")
    private LocalDate shiftDate;

    /** 개인 근무의 연장 — 분(1~720)과 붙는 쪽(BEFORE·AFTER), 잠근 한 줄 메모. 연장이 없으면 셋 다 비어 있다. */
    @Column(name = "overtime_minutes")
    private Integer overtimeMinutes;

    @Column(name = "overtime_side")
    private String overtimeSide;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "overtime_note_enc")
    private SealedText overtimeNoteEnc;

    /**
     * 지운 때. <b>읽기만 한다</b> — 쓰는 일은 {@link ScheduleDeletionSql}만 한다. 엔티티 읽기는 {@code @SQLRestriction}이 이미 거르고,
     * 이 칸은 벌크 JPQL(버전 올리기)이 지운 행을 건드리지 않게 조건에 적으려고 둔다.
     */
    @Column(name = "deleted_at", insertable = false, updatable = false)
    private OffsetDateTime deletedAt;

    @Version
    @Column(nullable = false)
    private long version;

    /**
     * 마지막으로 고친 때. 만들 때는 DB 기본값(지금)이 채우고, 고칠 때마다 {@link #touch()}가 올린다. "그거·방금 고친 일정"을
     * 가리키는 요청이 이 값으로 최근 일정을 고른다(3-6). 이 칸을 올리기 전에 고친 행은 만든 때에 머물러 있다.
     */
    @Column(name = "updated_at", insertable = false)
    private OffsetDateTime updatedAt;

    @PreUpdate
    void touch() {
        this.updatedAt = OffsetDateTime.now();
    }

    protected ScheduleEntity() {}

    private ScheduleEntity(
            UUID id,
            UUID userId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            String color,
            UUID categoryId,
            String source,
            boolean readOnly,
            UUID interpretationId,
            String sourcePlatform,
            String sourceRoomId,
            String sourceChannelName,
            String sourceExternalMessageId,
            String status,
            String recurrenceRule,
            OffsetDateTime recurrenceEndAt) {
        this.id = id;
        this.userId = userId;
        this.titleEnc = SealedText.of(title);
        this.descriptionEnc = SealedText.of(description);
        this.startAt = startAt;
        this.endAt = endAt;
        this.allDay = allDay;
        this.timezone = timezone;
        this.locationEnc = SealedText.of(location);
        this.color = color;
        this.categoryId = categoryId;
        this.source = source;
        this.readOnly = readOnly;
        this.interpretationId = interpretationId;
        this.sourcePlatform = sourcePlatform;
        this.sourceRoomId = sourceRoomId;
        this.sourceChannelName = sourceChannelName;
        this.sourceExternalMessageId = sourceExternalMessageId;
        this.status = status;
        this.recurrenceRule = recurrenceRule;
        this.recurrenceEndAt = recurrenceEndAt;
    }

    /**
     * 새 행. <b>생성자가 받지 않는 칸도 여기서 옮긴다</b> — {@link #apply}만 채우면 만들 때 적은 매주
     * 요일·기념일의 처음 해·며칠째 회차가 버려지고, 한 번 고친 뒤에야 살아난다.
     */
    static ScheduleEntity from(Schedule schedule) {
        ScheduleEntity entity = new ScheduleEntity(
                schedule.id(),
                schedule.userId(),
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone().getId(),
                schedule.location(),
                schedule.color(),
                schedule.categoryId(),
                schedule.source().name(),
                schedule.isReadOnly(),
                schedule.interpretationId(),
                messengerOrigin(schedule).platform(),
                messengerOrigin(schedule).roomId(),
                messengerOrigin(schedule).channelName(),
                messengerOrigin(schedule).externalMessageId(),
                schedule.status().name(),
                schedule.recurrence().name(),
                schedule.recurrenceEndAt());
        entity.recurrenceWeekdays = joinWeekdays(schedule.recurrenceWeekdays());
        entity.anniversarySinceYear = schedule.anniversarySinceYear();
        entity.milestoneDays = joinWeekdays(schedule.milestoneDays());
        entity.writeShift(schedule.personalShift());
        return entity;
    }

    private void writeShift(PersonalShift shift) {
        this.shiftTypeId = shift == null ? null : shift.typeId();
        this.shiftCode = shift == null ? null : shift.code();
        this.shiftName = shift == null ? null : shift.name();
        this.shiftColor = shift == null ? null : shift.color();
        this.shiftDate = shift == null ? null : shift.date();
        ShiftOvertime overtime = shift == null ? null : shift.overtime();
        this.overtimeMinutes = overtime == null ? null : overtime.minutes();
        this.overtimeSide = overtime == null ? null : overtime.side().name();
        this.overtimeNoteEnc = SealedText.of(overtime == null ? null : overtime.note());
    }

    private PersonalShift readShift() {
        if (shiftCode == null) {
            return null;
        }
        ShiftOvertime overtime = overtimeMinutes == null
                ? null
                : new ShiftOvertime(
                        overtimeMinutes, ShiftOvertime.Side.valueOf(overtimeSide), SealedText.textOf(overtimeNoteEnc));
        return new PersonalShift(shiftTypeId, shiftCode, shiftName, shiftColor, shiftDate, overtime);
    }

    /**
     * 관리 중인 이 엔티티에 도메인이 계산한 새 값을 얹는다. 분리된 엔티티를 새로 만들어 {@code merge}
     * 하지 않는 이유는 그것이 버전 검사를 무력화하기 때문이다 — 밖에서 만든 인스턴스는 자기가 어느
     * 버전을 읽고 고친 것인지 모른다.
     *
     * <p>{@code id}·{@code userId}·{@code version}은 얹지 않는다. 앞의 둘은 이 행의 정체성이고,
     * 버전은 Hibernate가 올린다.
     */
    void apply(Schedule schedule) {
        this.titleEnc = SealedText.of(schedule.title());
        this.descriptionEnc = SealedText.of(schedule.description());
        this.startAt = schedule.startAt();
        this.endAt = schedule.endAt();
        this.allDay = schedule.allDay();
        this.timezone = schedule.timezone().getId();
        this.locationEnc = SealedText.of(schedule.location());
        this.color = schedule.color();
        this.categoryId = schedule.categoryId();
        this.source = schedule.source().name();
        this.readOnly = schedule.isReadOnly();
        this.interpretationId = schedule.interpretationId();
        ScheduleOrigin messenger = messengerOrigin(schedule);
        this.sourcePlatform = messenger.platform();
        this.sourceRoomId = messenger.roomId();
        this.sourceChannelName = messenger.channelName();
        this.sourceExternalMessageId = messenger.externalMessageId();
        this.status = schedule.status().name();
        this.recurrenceRule = schedule.recurrence().name();
        this.recurrenceWeekdays = joinWeekdays(schedule.recurrenceWeekdays());
        this.anniversarySinceYear = schedule.anniversarySinceYear();
        this.milestoneDays = joinWeekdays(schedule.milestoneDays());
        this.recurrenceEndAt = schedule.recurrenceEndAt();
        writeShift(schedule.personalShift());
    }

    /**
     * 출처 칸에 적을 값. 바깥 캘린더에서 온 일정의 원본은 출처 칸이 아니라 이음에 있다 — 출처 칸은 메신저 전용이다.
     */
    private static ScheduleOrigin messengerOrigin(Schedule schedule) {
        return schedule.source() == ScheduleSource.CALENDAR ? ScheduleOrigin.none() : schedule.origin();
    }

    /** 이 트랜잭션에서 이음 표에 방금 쓴 가져온 원본을 얹는다. 하위 조회 칸은 저장되지 않는다. */
    void rememberImport(ScheduleOrigin origin) {
        this.importedProvider = origin.platform();
        this.importedCalendarId = origin.roomId();
        this.importedCalendarName = origin.channelName();
        this.importedEventId = origin.externalMessageId();
    }

    /** 이 트랜잭션에서 이음 표에 방금 쓴 짝을 얹는다. 하위 조회 칸은 저장되지 않는다. */
    void rememberPair(ExternalCalendarLink pair) {
        this.externalCalendarProvider = pair.provider();
        this.externalCalendarEventId = pair.eventId();
        this.externalCalendarImported = pair.imported();
    }

    Schedule toDomain(List<Integer> reminderMinutesBeforeList) {
        return new Schedule(
                id,
                userId,
                readTitle(),
                readDescription(),
                startAt,
                endAt,
                allDay,
                ZoneId.of(timezone),
                readLocation(),
                color,
                categoryId,
                ScheduleSource.valueOf(source),
                readOnly,
                interpretationId,
                ScheduleSource.CALENDAR.name().equals(source)
                        ? new ScheduleOrigin(
                                importedProvider, importedCalendarId, importedCalendarName, importedEventId)
                        : new ScheduleOrigin(sourcePlatform, sourceRoomId, sourceChannelName, sourceExternalMessageId),
                new ExternalCalendarLink(
                        externalCalendarProvider,
                        externalCalendarEventId,
                        Boolean.TRUE.equals(externalCalendarImported)),
                ScheduleStatus.valueOf(status),
                reminderMinutesBeforeList,
                recurrenceRule == null ? ScheduleRecurrence.NONE : ScheduleRecurrence.valueOf(recurrenceRule),
                recurrenceEndAt,
                splitWeekdays(recurrenceWeekdays),
                anniversarySinceYear,
                splitWeekdays(milestoneDays),
                rosterId,
                readShift());
    }

    /**
     * 비어 있으면 칸도 비운다. 빈 문자열을 남기면 "고른 적 없음"과 "골랐다 지웠음"이 갈린다.
     *
     * <p>요일과 기념일 회차가 같은 함수를 쓴다 — 둘 다 작은 정수 목록이고 조건으로 삼지 않는 값이다.
     */
    String readTitle() {
        return SealedText.textOf(titleEnc);
    }

    String readDescription() {
        return SealedText.textOf(descriptionEnc);
    }

    String readLocation() {
        return SealedText.textOf(locationEnc);
    }

    /**
     * 검색어가 이 일정에 걸리는지. <b>SQL이 하던 일을 여기서 한다</b> — 잠근 칸에는
     * {@code LOCATE(LOWER(...))}를 걸 수 없기 때문이다.
     *
     * <p>뜻은 그대로다: 제목·장소·설명 어느 하나에 <b>부분 일치</b>하고 <b>대소문자를 가리지 않는다</b>.
     * 부르는 쪽이 이미 낮춘 검색어를 넘긴다 — 낮추는 기준을 한 곳에 두려는 것이고, 그 까닭은
     * {@code JpaScheduleRepository}에 적혀 있다.
     */
    boolean matches(String loweredNeedle) {
        return matches(loweredNeedle, HiddenFields.none());
    }

    /** 보는 사람에게 가린 칸(메모·장소)에서는 찾지 않는다 — 찾으면 "가린 메모에 이 말이 있다"가 결과로 새어 나간다. */
    boolean matches(String loweredNeedle, HiddenFields hidden) {
        if (loweredNeedle == null || loweredNeedle.isEmpty()) {
            return true;
        }
        return contains(readTitle(), loweredNeedle)
                || (!hidden.hides(HiddenField.LOCATION) && contains(readLocation(), loweredNeedle))
                || (!hidden.hides(HiddenField.MEMO) && contains(readDescription(), loweredNeedle));
    }

    private static boolean contains(String haystack, String loweredNeedle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(loweredNeedle);
    }

    private static String joinWeekdays(List<Integer> weekdays) {
        return weekdays == null || weekdays.isEmpty()
                ? null
                : weekdays.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Integer> splitWeekdays(String stored) {
        return stored == null || stored.isBlank()
                ? List.of()
                : Arrays.stream(stored.split(",")).map(Integer::valueOf).toList();
    }

    UUID id() {
        return id;
    }

    String sourcePlatform() {
        return sourcePlatform;
    }

    String sourceRoomId() {
        return sourceRoomId;
    }

    /** 반복 계열인지. 대상 후보의 거리를 0으로 치는 판정에 쓴다 — 계열의 startAt은 첫 회차일 뿐이다. */
    boolean recurring() {
        return recurrenceRule != null && !"NONE".equals(recurrenceRule);
    }

    OffsetDateTime startAt() {
        return startAt;
    }

    OffsetDateTime endAt() {
        return endAt;
    }

    boolean allDay() {
        return allDay;
    }

    UUID categoryId() {
        return categoryId;
    }

    /** 읽은 때의 버전. 회차 예외를 쓰는 요청이 "읽은 그 버전"일 때만 올린다. */
    long version() {
        return version;
    }

    /**
     * {@code [from, to)} 안에 회차가 있는지, {@code zone}에서 센다. 규칙은 {@link ScheduleOccurrences}가 들고 있고,
     * 여기서는 그 판정에 필요한 칸만 채워 부른다 — 알림 목록은 판정과 무관해 읽지 않는다.
     */
    boolean occursWithin(OffsetDateTime from, OffsetDateTime to, java.time.ZoneId zone, OccurrenceOverrides overrides) {
        Schedule schedule = toDomain(List.of());
        return ScheduleOccurrences.of(schedule, zone == null ? schedule.timezone() : zone, overrides)
                .anyWithin(from, to);
    }
}
