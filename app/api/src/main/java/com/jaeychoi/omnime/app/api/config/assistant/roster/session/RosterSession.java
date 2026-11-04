package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/**
 * 근무표 만들기 세션 하나(기획 2026-10-30 근무표 서버 설계 7-2절) — 대화 한 줄기에 하나, 서버가 든다. 모델의 기억에 기대지 않는다: 매 턴 이것이
 * 지시문 끝에 붙고({@link RosterSessionPrompts}) 도구가 이것을 보고 다음에 물을 것을 정한다({@link RosterSessionDesk#next}).
 *
 * <p>정할 것은 칸이고 단계({@link Step})는 빠진 것을 묻는 기본 순서일 뿐이다. 어느 말이든 들어 있는 값은 먼저 채운다. 단계마다 "답했다"는 표시
 * ({@link #done})가 있다 — 기본값이 있는 단계(근무할 멤버·배정 방식·마감·특정 날 인원·근무 조건)도 한 번은 보이고 답을 받아야 넘어간다. 되돌아가기는
 * 그 표시만 지우고 값은 그대로 둔다.
 *
 * <p>담는 것은 이름·근무 규칙 초안·고른 근무 규칙 id·멤버 id와 이름·기간·방식·마감·특정 날 인원뿐이다. 모임장인지·근무 규칙이 있는지·멤버가 아직
 * 모임에 있는지는 담지 않고 쓸 때마다 다시 본다.
 */
final class RosterSession {

    /** 빠진 것을 묻는 기본 순서. 근무 규칙을 새로 만들 때만 {@code SHIFTS}~{@code RULE_CONFIRM}을 지난다. */
    enum Step {
        /** 1. 근무 규칙 고르기(0개면 새로 만들기로). */
        RULE,
        /** 1-a 근무 시간대(꼭). */
        SHIFTS,
        /** 1-b 필요 인원(꼭) — 포지션을 정하면 포지션별로 다시. */
        DEMAND,
        /** 1-c 포지션 — "없어요"도 답이다. */
        POSITIONS,
        /** 1-d 근무 조건 브리핑 — "그대로"도 답이다. */
        CONDITIONS,
        /** 1-e 근무 규칙 확인 카드. */
        RULE_CONFIRM,
        /** 2. 근무할 멤버와 포지션. */
        MEMBERS,
        /** 3. 기간. */
        PERIOD,
        /** 3. 배정 방식. */
        MODE,
        /** 3. 신청 마감(신청 받기일 때만). */
        DEADLINE,
        /** 4. 특정 날 인원 — "없어요"도 답이다. */
        DAY_DEMAND,
        /** 5. 근무표 확인 카드. */
        CONFIRM
    }

    /** 고른(또는 이 세션에서 저장한) 근무 규칙. */
    record Rule(UUID templateId, String name) {}

    /** 근무 규칙 초안의 근무 시간대 — 이름과 시각만. id·약칭·색은 저장할 때 정한다. */
    record ShiftDraft(String name, LocalTime start, LocalTime end, int breakMinutes) {}

    /** 근무 규칙 초안의 필요 인원 한 칸 — 근무 시간대·포지션은 이름이다. 포지션 없는 규칙이면 포지션이 비어 있다. */
    record DemandDraft(String shift, String position, int weekday, int weekend) {}

    /** 근무 조건 하나를 기본값에서 바꾼 것. {@code on}이 거짓이면 끈 것이다. */
    record ConditionChange(ConditionType type, Integer value, Boolean hard, boolean on) {}

    /**
     * 근무할 멤버 한 사람.
     *
     * @param positions 할 수 있는 포지션(근무 규칙 안의 id). 근무 규칙을 정하기 전이면 비어 있다
     * @param positionsKnown 포지션이 정해졌다(지난 근무표·말·기본값). 포지션이 둘 이상인 규칙에서 거짓이면 물어본다
     * @param saidPositions 근무 규칙을 정하기 전에 말한 포지션 이름 — 규칙을 정하면 id로 바꾼다
     */
    record Member(
            UUID userId, String name, List<String> positions, boolean positionsKnown, List<String> saidPositions) {
        Member {
            positions = List.copyOf(positions == null ? List.of() : positions);
            saidPositions = saidPositions == null ? null : List.copyOf(saidPositions);
        }
    }

    /**
     * 임시 멤버(임시 멤버 서버 3) — Omnime을 쓰지 않는 사람을 이 근무표에만 이름으로 넣는다. 포지션은 말한 이름 그대로 두고 근무 규칙이 정해진
     * 뒤에 id로 옮긴다(비면 모든 포지션).
     *
     * @param saidPositions 말한 포지션 이름. "ALL"이거나 비면 모든 포지션
     * @param weeklyMaxDays 주간 최대 근무일수. 비면 근무 조건 그대로
     */
    record Guest(String name, List<String> saidPositions, Integer weeklyMaxDays) {
        Guest {
            saidPositions = List.copyOf(saidPositions == null ? List.of() : saidPositions);
        }
    }

    /** 특정 날 인원 — 근무표에 들어갈 그대로(근무 시간대·포지션 id, 그날 그 칸의 인원). */
    record DayNeed(LocalDate date, String shiftId, String positionId, int count) {}

    /** 근무 규칙 초안(1-a~1-d). 저장하면 {@code savedTemplateId}가 찬다 — 다시 고쳐 저장하면 그 근무 규칙을 고친다. */
    static final class RuleDraft {
        List<ShiftDraft> shifts = new ArrayList<>();
        /** 비면 아직 묻지 않았다. 빈 목록이면 "없어요". */
        List<String> positions;

        List<DemandDraft> demand = new ArrayList<>();
        List<ConditionChange> conditions = new ArrayList<>();
        String name;
        UUID savedTemplateId;
    }

    UUID id;
    UUID userId;
    UUID teamId;
    String teamName;
    /** 마지막으로 물은 단계 — 그 단계의 카드를 이미 보였는지 가른다. */
    Step asked;

    Set<Step> done = EnumSet.noneOf(Step.class);
    Rule rule;
    /** 적용되는 근무 규칙 카드를 보였다. */
    boolean ruleShown;

    RuleDraft draft;
    List<Member> members = new ArrayList<>();
    /** 근무할 멤버를 어디서 왔나 — LAST_ROSTER(지난 근무표)·TEAM(모임 전원)·SAID(말한 이름). 비면 아직 채우지 않았다. */
    String membersFrom;

    List<Guest> guests = new ArrayList<>();

    LocalDate start;
    LocalDate end;
    RosterMode mode;
    Instant deadline;
    List<DayNeed> dayNeeds = new ArrayList<>();
    /** 마지막으로 물은 말 — 다음 턴 지시문 끝에 붙는다(맡긴 에이전트는 앞 대화가 없다). */
    String lastAsk;
    /** 아직 정하지 않은 단계 — 지시문 끝에 붙는다. */
    List<String> missing = new ArrayList<>();

    Instant startedAt;
    Instant updatedAt;

    static RosterSession start(UUID userId, UUID teamId, String teamName, Instant now) {
        RosterSession session = new RosterSession();
        session.id = UUID.randomUUID();
        session.userId = userId;
        session.teamId = teamId;
        session.teamName = teamName;
        session.startedAt = now;
        session.updatedAt = now;
        return session;
    }

    boolean answered(Step step) {
        return done.contains(step);
    }

    // ---- JSON ----

    JsonNode toJson() {
        JsonNodeFactory f = JsonNodeFactory.instance;
        ObjectNode node = f.objectNode()
                .put("id", id.toString())
                .put("userId", userId.toString())
                .put("teamId", teamId.toString())
                .put("teamName", teamName)
                .put("asked", asked == null ? null : asked.name())
                .put("ruleShown", ruleShown)
                .put("membersFrom", membersFrom)
                .put("start", start == null ? null : start.toString())
                .put("end", end == null ? null : end.toString())
                .put("mode", mode == null ? null : mode.name())
                .put("deadline", deadline == null ? null : deadline.toString())
                .put("lastAsk", lastAsk)
                .put("startedAt", startedAt.toString())
                .put("updatedAt", updatedAt.toString());
        ArrayNode missingNode = node.putArray("missing");
        missing.forEach(missingNode::add);
        ArrayNode doneNode = node.putArray("done");
        done.forEach(step -> doneNode.add(step.name()));
        if (rule != null) {
            node.putObject("rule")
                    .put("templateId", rule.templateId().toString())
                    .put("name", rule.name());
        }
        if (draft != null) {
            ObjectNode d = node.putObject("draft").put("name", draft.name);
            if (draft.savedTemplateId != null) {
                d.put("savedTemplateId", draft.savedTemplateId.toString());
            }
            ArrayNode shifts = d.putArray("shifts");
            draft.shifts.forEach(shift -> shifts.addObject()
                    .put("name", shift.name())
                    .put("start", shift.start().toString())
                    .put("end", shift.end().toString())
                    .put("breakMinutes", shift.breakMinutes()));
            if (draft.positions != null) {
                ArrayNode positions = d.putArray("positions");
                draft.positions.forEach(positions::add);
            }
            ArrayNode demand = d.putArray("demand");
            draft.demand.forEach(cell -> demand.addObject()
                    .put("shift", cell.shift())
                    .put("position", cell.position())
                    .put("weekday", cell.weekday())
                    .put("weekend", cell.weekend()));
            ArrayNode conditions = d.putArray("conditions");
            draft.conditions.forEach(change -> {
                ObjectNode c =
                        conditions.addObject().put("type", change.type().name()).put("on", change.on());
                if (change.value() != null) {
                    c.put("value", change.value());
                }
                if (change.hard() != null) {
                    c.put("hard", change.hard());
                }
            });
        }
        ArrayNode membersNode = node.putArray("members");
        members.forEach(member -> {
            ObjectNode m = membersNode
                    .addObject()
                    .put("userId", member.userId().toString())
                    .put("name", member.name())
                    .put("positionsKnown", member.positionsKnown());
            ArrayNode positions = m.putArray("positions");
            member.positions().forEach(positions::add);
            if (member.saidPositions() != null) {
                ArrayNode said = m.putArray("saidPositions");
                member.saidPositions().forEach(said::add);
            }
        });
        ArrayNode guestsNode = node.putArray("guests");
        guests.forEach(guest -> {
            ObjectNode g = guestsNode.addObject().put("name", guest.name());
            if (guest.weeklyMaxDays() != null) {
                g.put("weeklyMaxDays", guest.weeklyMaxDays());
            }
            ArrayNode said = g.putArray("saidPositions");
            guest.saidPositions().forEach(said::add);
        });
        ArrayNode needs = node.putArray("dayNeeds");
        dayNeeds.forEach(need -> needs.addObject()
                .put("date", need.date().toString())
                .put("shiftId", need.shiftId())
                .put("positionId", need.positionId())
                .put("count", need.count()));
        return node;
    }

    static RosterSession fromJson(JsonNode node) {
        RosterSession session = new RosterSession();
        session.id = UUID.fromString(node.path("id").asText());
        session.userId = UUID.fromString(node.path("userId").asText());
        session.teamId = UUID.fromString(node.path("teamId").asText());
        session.teamName = node.path("teamName").asText("");
        session.asked = text(node, "asked").map(Step::valueOf).orElse(null);
        session.ruleShown = node.path("ruleShown").asBoolean(false);
        session.membersFrom = text(node, "membersFrom").orElse(null);
        session.start = text(node, "start").map(LocalDate::parse).orElse(null);
        session.end = text(node, "end").map(LocalDate::parse).orElse(null);
        session.mode = text(node, "mode").map(RosterMode::valueOf).orElse(null);
        session.deadline = text(node, "deadline").map(Instant::parse).orElse(null);
        session.lastAsk = text(node, "lastAsk").orElse(null);
        node.path("missing").forEach(step -> session.missing.add(step.asText()));
        session.startedAt = Instant.parse(node.path("startedAt").asText());
        session.updatedAt = Instant.parse(node.path("updatedAt").asText());
        node.path("done").forEach(step -> session.done.add(Step.valueOf(step.asText())));
        if (node.hasNonNull("rule")) {
            JsonNode rule = node.get("rule");
            session.rule = new Rule(
                    UUID.fromString(rule.path("templateId").asText()),
                    rule.path("name").asText(""));
        }
        if (node.hasNonNull("draft")) {
            JsonNode d = node.get("draft");
            RuleDraft draft = new RuleDraft();
            draft.name = text(d, "name").orElse(null);
            draft.savedTemplateId =
                    text(d, "savedTemplateId").map(UUID::fromString).orElse(null);
            d.path("shifts")
                    .forEach(shift -> draft.shifts.add(new ShiftDraft(
                            shift.path("name").asText(),
                            LocalTime.parse(shift.path("start").asText()),
                            LocalTime.parse(shift.path("end").asText()),
                            shift.path("breakMinutes").asInt())));
            if (d.has("positions")) {
                draft.positions = new ArrayList<>();
                d.get("positions").forEach(position -> draft.positions.add(position.asText()));
            }
            d.path("demand")
                    .forEach(cell -> draft.demand.add(new DemandDraft(
                            cell.path("shift").asText(),
                            text(cell, "position").orElse(null),
                            cell.path("weekday").asInt(),
                            cell.path("weekend").asInt())));
            d.path("conditions")
                    .forEach(change -> draft.conditions.add(new ConditionChange(
                            ConditionType.valueOf(change.path("type").asText()),
                            change.hasNonNull("value") ? change.get("value").asInt() : null,
                            change.hasNonNull("hard") ? change.get("hard").asBoolean() : null,
                            change.path("on").asBoolean(true))));
            session.draft = draft;
        }
        node.path("members").forEach(member -> {
            List<String> positions = new ArrayList<>();
            member.path("positions").forEach(position -> positions.add(position.asText()));
            List<String> said = null;
            if (member.has("saidPositions")) {
                List<String> names = new ArrayList<>();
                member.get("saidPositions").forEach(name -> names.add(name.asText()));
                said = names;
            }
            session.members.add(new Member(
                    UUID.fromString(member.path("userId").asText()),
                    member.path("name").asText(""),
                    positions,
                    member.path("positionsKnown").asBoolean(false),
                    said));
        });
        node.path("guests").forEach(guest -> {
            List<String> said = new ArrayList<>();
            guest.path("saidPositions").forEach(name -> said.add(name.asText()));
            session.guests.add(new Guest(
                    guest.path("name").asText(""),
                    said,
                    guest.hasNonNull("weeklyMaxDays")
                            ? guest.get("weeklyMaxDays").asInt()
                            : null));
        });
        node.path("dayNeeds")
                .forEach(need -> session.dayNeeds.add(new DayNeed(
                        LocalDate.parse(need.path("date").asText()),
                        need.path("shiftId").asText(),
                        text(need, "positionId").orElse(null),
                        need.path("count").asInt())));
        return session;
    }

    private static Optional<String> text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? Optional.empty() : Optional.of(value.asText());
    }
}
