package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseUnmatched;

/**
 * 코스 고치기를 저장하는 모양({@code course_edits_enc}·{@code course_before_enc}). 도메인 레코드를 그대로 쓰지 않는 이유는
 * {@code ScheduleProposalEntity.StoredReference}와 같다 — 저장된 JSON이 코드보다 오래 산다. 날·시각은 글이다({@code 2026-10-03},
 * {@code 10:00}) — 매퍼에 시간 모듈을 붙이지 않는다.
 *
 * <p>못 읽는 값은 빈 것으로 읽는다 — 새 여정을 고친 생성 제안의 건너뛴 줄이나 되돌리기 재료 한 칸 때문에 목록 조회를 500으로
 * 만들지 않는다. 코스 고치기 제안 자체는 줄이 없으면 성립하지 않는다(하위 작업 제안과 같다).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record StoredCourseEdits(List<Line> lines, List<Missed> unmatched) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 고칠 줄 하나. {@code kind}는 {@code ADD}·{@code CHANGE}·{@code REMOVE}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Line(String kind, Words said, Stop set, UUID stopId, Stop before) {}

    /** 찾지 못해 건너뛴 줄. {@code reason}은 {@code NOT_FOUND}·{@code MANY}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Missed(String kind, Words said, String reason) {}

    /** 가리킨 말. {@code tripDay}는 여정의 몇째 날이다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Words(String title, String day, Integer tripDay, String time) {}

    /** 곳 하나 또는 얹을 칸. 반영하기 직전의 코스 줄이면 {@code id}가 있다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Stop(UUID id, String day, Integer tripDay, String time, String title, String location) {}

    /** 반영할 줄도 건너뛴 줄도 없으면 칸을 비운다. */
    static String edits(CourseEdits edits) {
        if (edits.lines().isEmpty() && edits.unmatched().isEmpty()) {
            return null;
        }
        return write(new StoredCourseEdits(
                edits.lines().stream().map(StoredCourseEdits::lineOf).toList(),
                edits.unmatched().stream()
                        .map(missed -> new Missed(
                                missed.kind().name(),
                                wordsOf(missed.said()),
                                missed.reason().name()))
                        .toList()));
    }

    static String before(CourseEdits edits) {
        if (edits.before().isEmpty()) {
            return null;
        }
        return write(edits.before().stream()
                .map(line -> new Stop(
                        line.id(), textOf(line.day()), null, textOf(line.time()), line.title(), line.location()))
                .toList());
    }

    static CourseEdits read(String editsJson, String beforeJson) {
        List<CourseEdit> lines = List.of();
        List<CourseUnmatched> unmatched = List.of();
        List<CourseStopLine> before = List.of();
        try {
            if (editsJson != null && !editsJson.isBlank()) {
                StoredCourseEdits stored = JSON.readValue(editsJson, StoredCourseEdits.class);
                lines = orEmpty(stored.lines()).stream()
                        .map(line -> new CourseEdit(
                                CourseEdit.Kind.valueOf(line.kind()),
                                wordsOf(line.said()),
                                setOf(line.set()),
                                line.stopId(),
                                stopOf(line.before())))
                        .toList();
                unmatched = orEmpty(stored.unmatched()).stream()
                        .map(missed -> new CourseUnmatched(
                                CourseEdit.Kind.valueOf(missed.kind()),
                                wordsOf(missed.said()),
                                CourseUnmatched.Reason.valueOf(missed.reason())))
                        .toList();
            }
            if (beforeJson != null && !beforeJson.isBlank()) {
                before = JSON.readValue(beforeJson, new TypeReference<List<Stop>>() {}).stream()
                        .map(stop -> new CourseStopLine(
                                stop.id(), dayOf(stop.day()), timeOf(stop.time()), stop.title(), stop.location()))
                        .toList();
            }
        } catch (JsonProcessingException | IllegalArgumentException | DateTimeException unreadable) {
            return CourseEdits.none();
        }
        if (lines.isEmpty() && unmatched.isEmpty() && before.isEmpty()) {
            return CourseEdits.none();
        }
        return new CourseEdits(lines, unmatched, before);
    }

    private static Line lineOf(CourseEdit line) {
        CourseStopSet set = line.set();
        DraftCourseStop before = line.before();
        return new Line(
                line.kind().name(),
                wordsOf(line.said()),
                set == null
                        ? null
                        : new Stop(
                                null,
                                textOf(set.day()),
                                set.tripDay(),
                                textOf(set.time()),
                                set.title(),
                                set.location()),
                line.stopId(),
                before == null
                        ? null
                        : new Stop(
                                null,
                                textOf(before.day()),
                                null,
                                textOf(before.time()),
                                before.title(),
                                before.location()));
    }

    private static Words wordsOf(CourseStopWords said) {
        return said == null ? null : new Words(said.title(), textOf(said.day()), said.tripDay(), textOf(said.time()));
    }

    private static CourseStopWords wordsOf(Words said) {
        return said == null
                ? null
                : new CourseStopWords(said.title(), dayOf(said.day()), said.tripDay(), timeOf(said.time()));
    }

    private static CourseStopSet setOf(Stop stop) {
        return stop == null
                ? null
                : new CourseStopSet(
                        dayOf(stop.day()), stop.tripDay(), timeOf(stop.time()), stop.title(), stop.location());
    }

    private static DraftCourseStop stopOf(Stop stop) {
        return stop == null
                ? null
                : new DraftCourseStop(dayOf(stop.day()), timeOf(stop.time()), stop.title(), stop.location());
    }

    private static String textOf(Object value) {
        return value == null ? null : value.toString();
    }

    private static LocalDate dayOf(String text) {
        return text == null ? null : LocalDate.parse(text);
    }

    private static LocalTime timeOf(String text) {
        return text == null ? null : LocalTime.parse(text);
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write course edits", e);
        }
    }
}
