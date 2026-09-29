package com.jaeychoi.omnime.infrastructure.persistence.interpretation.view;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 요청 하나의 보기 답. 잡 id가 곧 id다 — 요청 하나에 답 하나이고, 다시 남기면 같은 행을 고친다.
 *
 * <p>{@code items}는 줄의 JSON 배열이고 차례가 번호다. 날짜는 ISO 글자다 — 매퍼에 시간 모듈을 달지 않으려고.
 */
@Entity
@Table(name = "interpretation_job_views")
class InterpretationJobViewEntity {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<StoredItem>> ITEM_LIST = new TypeReference<>() {};

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    @Column(name = "kinds")
    private String kinds;

    /** 사용자가 한 말이라 잠근다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "query_enc")
    private SealedText queryEnc;

    @Column(name = "status")
    private String status;

    @Column(name = "next_match", nullable = false)
    private boolean nextMatch;

    @Column(nullable = false)
    private int total;

    @Column(nullable = false)
    private String items;

    protected InterpretationJobViewEntity() {}

    private InterpretationJobViewEntity(UUID jobId, CalendarViewAnswer answer) {
        ViewConditions conditions = answer.conditions();
        this.jobId = jobId;
        this.fromDate = conditions.from();
        this.toDate = conditions.to();
        this.kinds = conditions.kinds().isEmpty()
                ? null
                : conditions.kinds().stream().map(ViewKind::name).collect(Collectors.joining(","));
        this.queryEnc = SealedText.of(conditions.query());
        this.status = conditions.status() == null ? null : conditions.status().name();
        this.nextMatch = conditions.next();
        this.total = answer.total();
        this.items = writeItems(answer.items());
    }

    static InterpretationJobViewEntity of(UUID jobId, CalendarViewAnswer answer) {
        return new InterpretationJobViewEntity(jobId, answer);
    }

    UUID jobId() {
        return jobId;
    }

    CalendarViewAnswer toDomain() {
        List<ViewKind> kindList = kinds == null
                ? List.of()
                : Arrays.stream(kinds.split(",")).map(ViewKind::valueOf).toList();
        return new CalendarViewAnswer(
                new ViewConditions(
                        fromDate,
                        toDate,
                        kindList,
                        SealedText.textOf(queryEnc),
                        status == null ? null : ViewStatus.valueOf(status),
                        nextMatch),
                total,
                readItems(items));
    }

    private static String writeItems(List<ViewItem> items) {
        try {
            return OBJECT_MAPPER.writeValueAsString(items.stream()
                    .map(item -> new StoredItem(
                            item.scheduleId().toString(),
                            item.occurrenceDate() == null
                                    ? null
                                    : item.occurrenceDate().toString()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Calendar view items could not be serialized", e);
        }
    }

    private static List<ViewItem> readItems(String json) {
        try {
            return OBJECT_MAPPER.readValue(json, ITEM_LIST).stream()
                    .map(item -> new ViewItem(
                            UUID.fromString(item.scheduleId()),
                            item.occurrenceDate() == null ? null : LocalDate.parse(item.occurrenceDate())))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Calendar view items could not be read", e);
        }
    }

    /** 답의 한 줄. */
    private record StoredItem(String scheduleId, String occurrenceDate) {}
}
