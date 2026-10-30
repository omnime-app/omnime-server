package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;

/** 확인 카드를 남기는 도구들(모임 관리·메모·근무)이 함께 쓰는 한 줄. */
public final class ActionCards {

    /** 카드 한 줄에 싣는 사람의 글 길이. 넘으면 줄임표로 자른다 — 전체는 카드의 보이는 칸에 있다. */
    static final int SUMMARY_CHARS = 30;

    private ActionCards() {}

    /**
     * 카드를 누르면 열 앱 화면 — 근무 카드({@code RosterDesk#screen})와 같은 꼴이다. {@code screen}은 앱의 화면 이름이고, 그 화면을 그 대상으로
     * 여는 id(teamId·pollId·scheduleId·userId·requestId·memoId)는 이 객체에 평평하게 얹는다. 채울 값은 {@link #edit}의 {@code prefill}이다.
     *
     * <p><b>id는 그 사람이 앱에서 볼 수 있는 것만 싣는다.</b> 카드를 만들 때 고른 사람·신청은 앱의 같은 화면이 보이는 목록(차단 사이는 빠진다)에서
     * 왔다 — 그 밖의 id를 새로 꺼내 얹지 않는다.
     */
    static ObjectNode screen(String screen) {
        return JsonNodeFactory.instance.objectNode().put("screen", screen);
    }

    /** [수정하기]가 열 화면 — 그 화면에 {@code prefill}을 채워 연다. 폼은 지금 값을 다시 읽고 그 위에 이 값을 얹는다(기획 6절). */
    static ObjectNode edit(ObjectNode screen, ObjectNode prefill) {
        ObjectNode edit = screen.deepCopy();
        edit.set("prefill", prefill);
        return edit;
    }

    /** 채울 값을 담을 빈 객체. */
    static ObjectNode prefill() {
        return JsonNodeFactory.instance.objectNode();
    }

    /**
     * 카드의 보이는 칸에 본문 누르기({@code open})와 [수정하기]({@code edit})를 싣는다. 없으면 {@code null}이다 — 앱이 본문 누르기·[수정하기]를
     * 그리지 않는다. 근무 카드처럼 두 칸은 언제나 함께 있다.
     */
    static ObjectNode entry(ObjectNode shown, ObjectNode open, ObjectNode edit) {
        if (open == null) {
            shown.putNull("open");
        } else {
            shown.set("open", open);
        }
        if (edit == null) {
            shown.putNull("edit");
        } else {
            shown.set("edit", edit);
        }
        return shown;
    }

    public static String clipped(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() > SUMMARY_CHARS ? line.substring(0, SUMMARY_CHARS) + "…" : line;
    }

    /**
     * 카드를 남기고 모델에게는 "확인을 기다린다"만 알린다. 실행했다고 말할 거리를 주지 않는다.
     *
     * <p>카드의 {@code shown}과 요약은 만들 때의 글이다 — 그 뒤 일정을 지워도 그 사람의 지난 대화·기다리는 카드에는 제목이 남는다. 자기 일정의
     * 글을 자기에게 보이는 것이라 그대로 둔다(2026-10-28 결정). 카드를 누르면 실행기가 일정을 다시 읽어 지운 일정은 실패한다.
     */
    public static ToolOutput offer(
            PendingActions actions, ToolContext context, String kind, ObjectNode payload, String summary) {
        return outputOf(actions, context, actions.offer(context, kind, payload, summary));
    }

    /**
     * 남긴 카드를 모델에게 알린다. 기다리는 카드면 "확인을 기다린다"만, 바로 한 일({@link AutoApply})이면 했다는 것과 되돌릴 수 있는지만
     * 싣는다 — 모델이 "했어요"와 "카드에서 확인해 주세요"를 가를 수 있게.
     */
    public static ToolOutput outputOf(PendingActions actions, ToolContext context, PendingAction action) {
        context.trail().produced(AssistantKinds.ACTION, action.id());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("kind", action.kind());
        if (action.autoApplied()) {
            fields.put("applied", true);
            fields.put("undoable", actions.undoableUntil(action).isPresent());
        } else {
            fields.put("waiting_for", "the user to confirm on the card");
        }
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.ACTION, action.id(), fields)));
    }
}
