package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Locale;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 내 일정 공유 카드 — 새 링크·자리 바꾸기·한 사람 빼기·공유 멈추기를 도구 하나로 받는다(2026-10-31 역할 점검 Q2). 넷 다 대상(내 개인 일정)·권한(주인만)·
 * 처리(늘 카드)가 같고 무엇을 할지만 달라, 모델이 볼 도구를 하나로 줄였다. 고른 일은 그 카드({@link ShareLinkCard} 등)가 그대로 맡는다 — 검사·
 * 까닭·카드 종류({@code share_link}·{@code share_role}·{@code share_remove}·{@code share_stop})와 누르면 하는 일이 묶기 전과 같아 앱은 바뀌지
 * 않는다. 공유받은 일정 나가기({@code propose_leave_schedule})는 권한이 반대라 따로 둔다.
 */
@RequiredArgsConstructor
public final class ProposeShareTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_share",
            "Propose managing who a personal schedule of the user is shared with: LINK (a new invite link; the user "
                    + "gets it on the card, you never see it), ROLE (change what one person can do), REMOVE (take one "
                    + "person out) or STOP (remove every link and everyone; the schedule stays). The user confirms it "
                    + "on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule"),
                    ToolParam.text("action", "LINK, ROLE, REMOVE or STOP"),
                    ToolParam.optionalText("name", "ROLE and REMOVE: the person's name as list_sharing showed it"),
                    ToolParam.optionalText(
                            "role",
                            "LINK: VIEW (default), CHECK (tick off only) or EDIT. ROLE: the new one, required")),
            "공유 카드 준비 중");

    private final ShareLinkCard link;
    private final ShareRoleCard role;
    private final ShareRemoveCard remove;
    private final ShareStopCard stop;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        String action = input.requireText("action").strip().toUpperCase(Locale.ROOT);
        return switch (action) {
            case "LINK" -> link.propose(input, context);
            case "ROLE" -> {
                needs(input, "ROLE", "name");
                needs(input, "ROLE", "role");
                yield role.propose(input, context);
            }
            case "REMOVE" -> {
                needs(input, "REMOVE", "name");
                yield remove.propose(input, context);
            }
            case "STOP" -> stop.propose(input, context);
            default -> throw ToolRejectedException.invalidInput("action must be LINK, ROLE, REMOVE or STOP");
        };
    }

    /** 묶기 전에는 그 도구의 필수 칸이라 관문이 막았다 — 관문과 같은 거절({@code missing field})을 여기서 낸다. */
    private static void needs(ToolInput input, String action, String param) {
        if (input.text(param).isEmpty()) {
            throw ToolRejectedException.invalidInput("missing field: " + param + " (" + action + ")");
        }
    }
}
