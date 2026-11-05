package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.view.GetTeam;

import lombok.RequiredArgsConstructor;

/**
 * 모임 카드 도구(일정 조율 열기)가 함께 쓰는 창구 — 보이는 모임의 이름을 읽고, 확인 카드를 남긴다. 실행할 때는 그 유스케이스가 누른 사람으로 다시
 * 검사한다(남길 때 본 것을 믿지 않는다).
 *
 * <p>확인 카드 묶음은 카드 도구를 실행기로 갖는다. 서로를 가리켜 조립할 수 없으니 묶음은 나중에 받는다.
 */
@RequiredArgsConstructor
public final class TeamDesk {
    /** 남에게 보이는 글(제목)에 금칙어가 있다. */
    static final String NOT_ALLOWED = "CONTENT_NOT_ALLOWED";

    private final GetTeam getTeam;
    private final Supplier<PendingActions> actions;

    /** 보이는 모임의 이름(카드에 쓴다). */
    Optional<String> nameOf(ToolContext context, UUID teamId) {
        try {
            return Optional.of(
                    nameOf(getTeam.get(context.principal().userId(), teamId).team()));
        } catch (TeamNotFoundException hidden) {
            return Optional.empty();
        }
    }

    /** 카드를 남기고 모델에게는 "확인을 기다린다"만 알린다. */
    ToolOutput offer(ToolContext context, String kind, ObjectNode payload, String summary) {
        return ActionCards.offer(actions.get(), context, kind, payload, summary);
    }

    static String nameOf(Team team) {
        return team.name() == null ? "" : team.name();
    }
}
