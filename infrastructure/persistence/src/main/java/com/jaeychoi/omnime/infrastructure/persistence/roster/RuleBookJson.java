package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.rules.SwapRules;

/**
 * 근무 규칙 덩어리 ↔ jsonb. 모양은 이 파일의 문서 record가 정하고 도메인 record를 그대로 직렬화하지 않는다 — 도메인 이름을 바꿔도
 * 저장된 덩어리가 깨지지 않게. 읽을 때 도메인 생성자가 형을 다시 검사하므로 손으로 고친 행도 그대로 들어오지 못한다.
 *
 * <p>시각은 {@code "HH:mm"}, 날짜는 ISO 문자열이다 — 시간 모듈 없이 읽고 쓴다.
 *
 * <p>근무 바꾸기 묶음({@code swap})은 나중에 더한 칸이다 — 그 전에 저장된 덩어리에는 없고, 읽을 때 기본값으로 채운다(판 번호는 그대로).
 */
final class RuleBookJson {

    private static final ObjectMapper JSON = new ObjectMapper();

    private RuleBookJson() {}

    static String write(RuleBook book) {
        Document document = new Document(
                book.version(),
                book.positions().stream()
                        .map(position -> new PositionDocument(position.id(), position.name(), position.shortName()))
                        .toList(),
                book.shifts().stream()
                        .map(shift -> new ShiftDocument(
                                shift.id(),
                                shift.name(),
                                shift.code(),
                                shift.start().toString(),
                                shift.end().toString(),
                                shift.breakMinutes(),
                                shift.night(),
                                shift.color()))
                        .toList(),
                book.demand().stream()
                        .map(cell ->
                                new DemandDocument(cell.shiftId(), cell.positionId(), cell.weekday(), cell.weekend()))
                        .toList(),
                book.holidayMode().name(),
                book.conditions().stream()
                        .map(condition ->
                                new ConditionDocument(condition.type().name(), condition.value(), condition.hard()))
                        .toList(),
                book.pairs().stream()
                        .map(pair -> new PairDocument(
                                pair.kind().name(),
                                pair.first(),
                                pair.second(),
                                pair.from() == null ? null : pair.from().toString(),
                                pair.to() == null ? null : pair.to().toString(),
                                pair.hard()))
                        .toList(),
                new SwapDocument(
                        book.swap().enabled(),
                        book.swap().ownerApproval(),
                        book.swap().lockHours()));
        try {
            return JSON.writeValueAsString(document);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write a rule book", e);
        }
    }

    static RuleBook read(String json) {
        Document document;
        try {
            document = JSON.readValue(json, Document.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored rule book is not readable", e);
        }
        // 저장된 덩어리는 들어올 때 검사를 지났다. 여기서 틀리면 요청이 아니라 저장된 값이 틀린 것이라 400(규칙 오류)이 아니라 500이다.
        try {
            return toRuleBook(document);
        } catch (InvalidRuleBookException | IllegalArgumentException | DateTimeException e) {
            throw new IllegalStateException("stored rule book is invalid", e);
        }
    }

    private static RuleBook toRuleBook(Document document) {
        return new RuleBook(
                document.version(),
                document.positions().stream()
                        .map(position -> new Position(position.id(), position.name(), position.shortName()))
                        .toList(),
                document.shifts().stream()
                        .map(shift -> new ShiftType(
                                shift.id(),
                                shift.name(),
                                shift.code(),
                                LocalTime.parse(shift.start()),
                                LocalTime.parse(shift.end()),
                                shift.breakMinutes(),
                                shift.night(),
                                shift.color()))
                        .toList(),
                document.demand().stream()
                        .map(cell -> new Demand(cell.shiftId(), cell.positionId(), cell.weekday(), cell.weekend()))
                        .toList(),
                HolidayMode.valueOf(document.holidayMode()),
                document.conditions().stream()
                        .map(condition -> new Condition(
                                ConditionType.parse(condition.type()), condition.value(), condition.hard()))
                        .toList(),
                document.pairs().stream()
                        .map(pair -> new Pair(
                                PairKind.valueOf(pair.kind()),
                                pair.first(),
                                pair.second(),
                                pair.from() == null ? null : LocalDate.parse(pair.from()),
                                pair.to() == null ? null : LocalDate.parse(pair.to()),
                                pair.hard()))
                        .toList(),
                document.swap() == null
                        ? null
                        : new SwapRules(
                                document.swap().enabled(),
                                document.swap().ownerApproval(),
                                document.swap().lockHours()));
    }

    record Document(
            int version,
            List<PositionDocument> positions,
            List<ShiftDocument> shifts,
            List<DemandDocument> demand,
            String holidayMode,
            List<ConditionDocument> conditions,
            List<PairDocument> pairs,
            SwapDocument swap) {}

    record PositionDocument(String id, String name, String shortName) {}

    record ShiftDocument(
            String id,
            String name,
            String code,
            String start,
            String end,
            int breakMinutes,
            boolean night,
            String color) {}

    record DemandDocument(String shiftId, String positionId, int weekday, int weekend) {}

    record ConditionDocument(String type, Integer value, boolean hard) {}

    record PairDocument(String kind, UUID first, UUID second, String from, String to, boolean hard) {}

    record SwapDocument(boolean enabled, boolean ownerApproval, int lockHours) {}
}
