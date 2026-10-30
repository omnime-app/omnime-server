package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 나에게 온 근무 바꾸기와 내가 보낸 것(2-5절 "내 근무 바꾸기 어떻게 됐어?" · "나한테 온 거 있어?") — 앱의 "답할 근무 바꾸기" 목록과 같은
 * {@link ViewRosterSwaps#mine}(Q3, 화면과 대화가 같은 수). 열린 요청만이다.
 */
@RequiredArgsConstructor
public final class ListMyRosterSwapsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_my_roster_swaps",
            "The user's open shift swaps (근무 바꾸기): ones waiting for the user's answer and ones the user sent.",
            List.of(RosterDesk.TEAM),
            "근무 바꾸기 보는 중");

    private final RosterDesk desk;
    private final ViewRosterSwaps swaps;

    @Override
    public ToolSpec spec() {
        return SPEC;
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
        if (found.isEmpty()) {
            return ToolOutput.note("open_swaps", 0);
        }
        return ToolOutput.of(found);
    }
}
