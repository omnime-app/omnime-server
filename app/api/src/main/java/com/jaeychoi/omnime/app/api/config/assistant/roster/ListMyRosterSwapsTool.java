package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 나에게 온 근무 바꾸기와 내가 보낸 것(2-5절 "내 근무 바꾸기 어떻게 됐어?" · "나한테 온 거 있어?") — 앱의 "답할 근무 바꾸기" 목록과 같은
 * {@link ViewRosterSwaps#mine}(Q3, 화면과 대화가 같은 수). 열린 요청만이다. 모임장이 내게 물어본 대기 중인 칸({@link
 * AskRosterMember#pendingFor})도 함께 알린다 — "맡을게"가 근무 바꾸기인지 물어보기인지 모델이 가를 수 있게. 모임장이면 승인할 근무 바꾸기의 수도
 * 알리고, 내 것이 없으면 승인 목록 도구로 이어 가게 한다({@code call_next}).
 */
@RequiredArgsConstructor
public final class ListMyRosterSwapsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_my_roster_swaps",
            "The user's open shift swaps (근무 바꾸기): ones waiting for the user's answer and ones the user sent, and"
                    + " shifts the group leader asked the user to take (leader_asks, answered with propose_roster_ask_answer).",
            List.of(RosterDesk.TEAM),
            "근무 바꾸기 보는 중");

    private final RosterDesk desk;
    private final ViewRosterSwaps swaps;
    private final AskRosterMember asks;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·하고 싶은 말·근무 바꾸기의 말·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        ZoneId zone = desk.zoneOf(context);
        List<ToolEntity> found = new ArrayList<>();
        for (RosterDesk.TeamLabel team : desk.teams(context, input)) {
            ViewRosterSwaps.Mine mine;
            try {
                mine = swaps.mine(me, team.id());
            } catch (DomainException hidden) {
                continue;
            }
            List<SwapView> all = new ArrayList<>(mine.toAnswer());
            all.addAll(mine.sent());
            if (all.isEmpty()) {
                continue;
            }
            boolean owner = desk.isOwner(me, team.id());
            Map<UUID, String> people = desk.shownNames(
                    me,
                    owner,
                    all.stream()
                            .flatMap(view -> RosterDesk.peopleOf(view).stream())
                            .distinct()
                            .toList());
            mine.toAnswer()
                    .forEach(view -> found.add(
                            desk.swapEntity(view, people, zone, Map.of("group", team.name(), "list", "TO_ANSWER"))));
            mine.sent()
                    .forEach(view -> found.add(
                            desk.swapEntity(view, people, zone, Map.of("group", team.name(), "list", "SENT"))));
        }
        List<String> asked = new ArrayList<>();
        for (RosterDesk.TeamLabel team : desk.teams(context, input)) {
            try {
                asks.pendingFor(me, team.id())
                        .forEach(view -> asked.add(view.roster().title() + " · "
                                + RosterDesk.dayLabel(view.ask().date()) + " "
                                + RosterDesk.cellLabel(
                                        view.roster().rules(),
                                        view.ask().shiftId(),
                                        view.ask().positionId())));
            } catch (DomainException hidden) {
                // 모임에서 보이지 않으면 물어보기도 없다.
            }
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("open_swaps", found.size());
        notes.put("leader_asks", asked);
        // 모임장이 승인할 근무 바꾸기는 여기 없다 — 모임장의 "민지랑 서연 거 거절해 줘"가 이 도구로 와서 빈손이었다(실측 10-31). 승인할 것이
        // 있으면 그 수와 함께 승인 목록 도구로 이어 가게 한다.
        int toApprove = desk.all(context, input, RosterDesk.Need.OWNER).stream()
                .map(RosterDesk.Seat::card)
                .filter(card -> card != null && card.pendingSwapApprovals() != null)
                .mapToInt(card -> card.pendingSwapApprovals())
                .sum();
        if (toApprove > 0) {
            notes.put("swaps_to_approve", toApprove);
            if (found.isEmpty() && asked.isEmpty()) {
                notes.put("call_next", "list_roster_swap_approvals");
            }
        }
        return new ToolOutput(found, notes);
    }
}
