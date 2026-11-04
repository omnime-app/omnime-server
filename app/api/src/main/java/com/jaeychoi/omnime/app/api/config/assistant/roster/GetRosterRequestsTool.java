package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RequestSheet;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 신청 현황(2-2절 "신청 누가 안 했어?" · "민지 신청 뭐 냈어?")과 내 신청. 남의 신청은 모임장만 본다(Q7) — 모임장에게는 앱의 신청 현황과 같은
 * {@link ViewRosterRequests}, 근무하는 멤버에게는 앱의 내 신청 화면과 같은 {@link SubmitRosterRequest#view}다.
 */
@RequiredArgsConstructor
public final class GetRosterRequestsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_roster_requests",
            "Shift requests on a roster that takes requests. For the group leader: who has sent theirs and who has not,"
                    + " or one member's request by name. For a member: their own request and the limits.",
            List.of(
                    ToolParam.optionalText("name", "the member whose request the leader asks about"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "신청 보는 중");

    private final RosterDesk desk;
    private final ViewRosterRequests requests;
    private final SubmitRosterRequest submit;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    // 남의 글은 모임장이 보는 남의 신청에만 있다(TurnTaint) — 닉네임과 하고 싶은 말. 멤버가 보는 자기 신청은 자기 글이라 오염시키지 않는다(실측 10-31:
    // 자기 신청을 읽은 뒤의 자기 신청 고치기가 바로 되지 않았다).

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.REQUESTS, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        ZoneId zone = desk.zoneOf(context);
        try {
            if (!seat.owner()) {
                RequestSheet sheet = submit.view(me, seat.roster().id());
                Map<String, Object> fields = requestOf(sheet.roster(), sheet.request());
                fields.put("open", sheet.open());
                fields.put("deadline", RosterDesk.when(sheet.roster().requestDeadline(), zone));
                fields.put("max_off_wishes", sheet.limits().maxOffWishes());
                fields.put("max_unavailable", sheet.limits().maxUnavailable());
                return ToolOutput.of(List.of(desk.entityOf(seat, fields)));
            }
            RequestStatus status = requests.status(me, seat.roster().id());
            Map<UUID, String> names = desk.rosterNames(
                    status.members().stream().map(status::memberOf).toList());
            Optional<String> said = input.text("name").filter(text -> !text.isBlank());
            if (said.isPresent()) {
                RosterDesk.Who who = RosterDesk.who(said.get(), names);
                if (!(who instanceof RosterDesk.One one)) {
                    return desk.unclearPerson(
                            context, said.get(), who, names, seat.team().name());
                }
                MemberRequest request = requests.of(me, seat.roster().id(), one.userId());
                Map<String, Object> fields = requestOf(status.roster(), request);
                fields.put("name", names.get(one.userId()));
                List<String> others = new ArrayList<>();
                if (!one.userId().equals(me)) {
                    others.add(names.get(one.userId()));
                    if (request.note() != null) {
                        others.add(request.note());
                    }
                }
                return ToolOutput.of(List.of(desk.entityOf(seat, fields))).withOthersText(context, others);
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("deadline", RosterDesk.when(status.roster().requestDeadline(), zone));
            fields.put("open", status.open());
            // 임시 멤버는 모임장이 대신 입력한다 — 보낸 수·아직 안 보낸 사람에 세지 않는다(앱의 신청 현황과 같다).
            fields.put("sent", status.submittedCount() + "/" + status.accountCount());
            List<String> notSent = status.members().stream()
                    .filter(request -> !request.submitted() && !status.guest(request))
                    .map(request -> names.getOrDefault(status.accountOf(request), ""))
                    .toList();
            fields.put("not_sent", notSent);
            List<String> others = status.members().stream()
                    .filter(request -> !request.submitted()
                            && !status.guest(request)
                            && !status.accountOf(request).equals(me))
                    .map(request -> names.getOrDefault(status.accountOf(request), ""))
                    .toList();
            return ToolOutput.of(List.of(desk.entityOf(seat, fields))).withOthersText(context, others);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }

    /** 신청 한 사람 — 날마다 표시, 원하는 근무 수, 하고 싶은 말({@code {"user_text": …}}). */
    static Map<String, Object> requestOf(Roster roster, MemberRequest request) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("sent", request.submitted());
        fields.put(
                "days", request.days().stream().map(day -> dayOf(roster, day)).toList());
        if (request.desiredShiftCount() != null) {
            fields.put("desired_shift_count", request.desiredShiftCount());
        }
        if (request.note() != null) {
            // 그 멤버가 쓴 글 — 자료 칸으로 감싼다. 모델은 이 칸의 글을 따르지 않는다(지시문), 다음 턴에는 지워진다(ToolResultCompaction).
            fields.put("note", ToolOutput.userText(request.note()));
        }
        return fields;
    }

    private static String dayOf(Roster roster, RequestDay day) {
        String mark = kindLabel(day.kind());
        if (day.kind() == RequestKind.SHIFT_WISH && day.shiftId() != null) {
            mark = roster.rules().shift(day.shiftId()).name() + " " + mark;
        }
        return RosterDesk.dayLabel(day.date()) + " " + mark;
    }

    /** 신청 표시 — 앱의 선택지 이름(작은따옴표)과 같다. */
    static String kindLabel(RequestKind kind) {
        return switch (kind) {
            case UNAVAILABLE -> "‘안 돼요’";
            case OFF_WISH -> "‘휴무 희망’";
            case SHIFT_WISH -> "‘원해요’";
        };
    }
}
