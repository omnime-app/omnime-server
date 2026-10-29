package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.TeamDetail;

import lombok.RequiredArgsConstructor;

/**
 * 모임 관리 도구들이 함께 쓰는 창구 — 모임장인지 미리 보고, 확인 카드를 남긴다. 미리 보는 것은 할 수 없는 카드를 내밀지 않기 위해서다.
 * 실행할 때는 그 유스케이스가 누른 사람으로 다시 검사한다(남길 때 본 것을 믿지 않는다).
 *
 * <p>확인 카드 묶음은 이 도구들을 실행기로 갖는다. 서로를 가리켜 조립할 수 없으니 묶음은 나중에 받는다.
 */
@RequiredArgsConstructor
public final class TeamDesk {
    /** 모델에게 돌려주는 까닭. 모임장이 아니면 할 수 없는 일이다. */
    static final String NOT_OWNER = "NOT_GROUP_OWNER";
    /** 남에게 보이는 글(이름·설명·제목)에 금칙어가 있다. */
    static final String NOT_ALLOWED = "CONTENT_NOT_ALLOWED";
    /** 끝났거나 지운(삭제 대기) 모임이라 그 일을 할 수 없다 — 앱은 410이다. */
    static final String NOT_ACTIVE = "GROUP_NOT_ACTIVE";
    /** 지운(삭제 대기) 모임이다. 7일 안에 되살릴 수 있다. */
    static final String DELETED = "GROUP_IS_DELETED";

    private final GetTeam getTeam;
    private final Supplier<PendingActions> actions;

    /** 이 사람이 모임장인 모임. 보이지만 모임장이 아니면 비어 있다. */
    Optional<Team> owned(ToolContext context, UUID teamId) {
        return detail(context.principal().userId(), teamId)
                .filter(detail -> detail.myRole() == TeamRole.OWNER)
                .map(TeamDetail::team);
    }

    /** 이 사람이 모임장인 모임과 그 멤버 수·자리. 보이지만 모임장이 아니면 비어 있다. */
    Optional<TeamDetail> ownedDetail(ToolContext context, UUID teamId) {
        return detail(context.principal().userId(), teamId).filter(detail -> detail.myRole() == TeamRole.OWNER);
    }

    /** 보이는 모임의 이름(카드에 쓴다). */
    Optional<String> nameOf(ToolContext context, UUID teamId) {
        return detail(context.principal().userId(), teamId).map(detail -> nameOf(detail.team()));
    }

    /**
     * 바로 해도 되면 바로 하고, 아니면 카드를 남긴다({@link AutoApply}). 모임 관리 중 바로 할 수 있는 것은 나만 있는 새 모임뿐이다.
     */
    ToolOutput offerOrApply(
            AutoApply autoApply,
            ToolContext context,
            String kind,
            ObjectNode payload,
            String summary,
            String doneSummary,
            Optional<Double> confidence) {
        return autoApply.offer(actions.get(), context, kind, payload, summary, doneSummary, confidence);
    }

    Optional<TeamDetail> detail(UUID userId, UUID teamId) {
        try {
            return Optional.of(getTeam.get(userId, teamId));
        } catch (TeamNotFoundException hidden) {
            return Optional.empty();
        }
    }

    /** 카드를 남기고 모델에게는 "확인을 기다린다"만 알린다. */
    ToolOutput offer(ToolContext context, String kind, ObjectNode payload, String summary) {
        return ActionCards.offer(actions.get(), context, kind, payload, summary);
    }

    /** 앱의 만들기·고치기 화면이 HTTP 경계에서 보는 금칙어 — 카드는 그 화면을 거치지 않으니 여기서 본다. */
    static boolean allowed(ContentFilter words, TeamDraft draft) {
        return words.allows(draft.name()) && (draft.description() == null || words.allows(draft.description()));
    }

    /** @throws com.jaeychoi.omnime.domain.moderation.word.ContentNotAllowedException 금칙어가 있다(앱과 같은 422) */
    static void requireAllowed(ContentFilter words, TeamDraft draft) {
        words.requireAllowed("name", draft.name());
        words.requireAllowed("description", draft.description());
    }

    static String nameOf(Team team) {
        return team.name() == null ? "" : team.name();
    }
}
