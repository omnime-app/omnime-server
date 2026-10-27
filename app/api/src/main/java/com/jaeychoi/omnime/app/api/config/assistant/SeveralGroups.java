package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.team.Team;

import lombok.RequiredArgsConstructor;

/**
 * 이름으로 사람을 고르는 모임 카드(내보내기·모임장 넘기기·가입 신청 답)의 막이 — <b>말에 모임이 없고 그 사람이 내가 모임장인 모임 둘 이상에
 * 있으면</b> 모델이 고른 모임을 믿지 않고 카드를 만들지 않는다(2026-10-28 기획 6절). 모임 이름들을 돌려주어 모델이 "어느 모임에서 …?"라고
 * 묻게 한다. 내가 모임장이 아닌 모임은 처음부터 빠진다 — 거기서는 어차피 할 수 없다.
 *
 * <p>"말에 모임이 있다"는 둘이다. 사람이 앱에서 고른 모임(턴 글의 {@code [t1]})이거나, 이번 턴 글에 그 모임 이름이 있다(띄어쓰기·대소문자는
 * 보지 않는다).
 */
@RequiredArgsConstructor
public final class SeveralGroups {
    static final String REASON = "MEMBER_IN_SEVERAL_GROUPS";

    /** 이 사람이 모임장인 모임. */
    @FunctionalInterface
    public interface LedTeams {
        List<Team> of(UUID userId);
    }

    private final LedTeams led;
    private final ConversationRefs refs;

    /**
     * @param chosen 모델이 고른 모임(내가 모임장인 것으로 이미 확인했다)
     * @param hasPerson 그 모임에 고른 사람이 있는가(멤버이거나 가입을 신청했다)
     * @return 카드를 만들지 않을 때의 덧말. 막지 않으면 비어 있다
     */
    Optional<ToolOutput> refusal(ToolContext context, Team chosen, Predicate<UUID> hasPerson) {
        if (named(context, chosen)) {
            return Optional.empty();
        }
        List<String> names = led.of(context.principal().userId()).stream()
                .filter(team -> hasPerson.test(team.id()))
                .map(TeamDesk::nameOf)
                .toList();
        if (names.size() < 2) {
            return Optional.empty();
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_proposed", REASON);
        notes.put("groups", names);
        return Optional.of(new ToolOutput(List.of(), notes));
    }

    /** 이번 턴 말이 그 모임을 가리키는가 — 앱에서 고른 참조이거나 이름이 들어 있다. */
    private boolean named(ToolContext context, Team team) {
        String said = context.turnText();
        String ref =
                refs.register(context.conversationId(), context.principal().userId(), AssistantKinds.TEAM, team.id());
        if (said.contains("[" + ref + "]") || said.contains("[" + ref + ",")) {
            return true;
        }
        String name = squeezed(TeamDesk.nameOf(team));
        return !name.isEmpty() && squeezed(said).contains(name);
    }

    private static String squeezed(String text) {
        return text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
