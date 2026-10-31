package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Collection;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * 이번 턴의 모델이 <b>다른 사람이 쓴 글</b>을 읽었다는 표시(오염 표시). 신청의 하고 싶은 말·근무 바꾸기의 말·남의 닉네임·남이 지은 모임 이름처럼,
 * 이 턴을 연 사람이 아닌 누군가가 적은 글이 도구 결과로 모델에게 갔으면 선다. 모델은 그 글에 숨은 지시(프롬프트 주입)에 끌려갈 수 있으므로, 선
 * 뒤로는 모델의 판단만으로 일어나는 쓰기를 막는다 — 바로 하기({@code AutoApply}·일정 제안의 자동 반영)는 모두 확인 카드가 되고, 카드 없는 쓰기(메모
 * 쓰기·고치기·모임 일정 숨기기)는 같은 일을 하는 확인 카드가 되며({@link AgentTool#cardWhenTainted}), 카드 닫기는 거절하고 카드의 버튼을 누르게
 * 한다. 사람이 카드를 보고 누르는 것은 그대로다.
 *
 * <p><b>한 턴에 하나이고 맡기기를 건너 함께 쓴다</b> — 안내가 맡긴 에이전트({@code ask_*})는 같은 표시를 받는다. 맡긴 쪽이 읽고 섰으면 돌아온 뒤 안내의
 * 다음 일(다른 {@code ask_*} 포함)도 오염된 턴이다. 한 번 서면 그 턴 안에서는 내리지 않는다. 다음 턴은 새 표시로 시작한다 — 앞 턴의 남의 글은 대화에
 * 다시 실을 때 지운다({@code ToolResultCompaction}).
 *
 * <p>서는 자리는 관문({@link ToolGate}) 하나다: 도구가 {@link AgentTool#surfacesOthersText}로 늘 남의 글을 낸다고 밝혔거나, 이번 결과가
 * {@link ToolOutput#othersText}로 밝혔을 때.
 */
public final class TurnTaint {
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final AtomicBoolean marked = new AtomicBoolean();

    /**
     * 이번 턴에 사람이 한 말과 글자로 맞지 않는 일정을 모델이 뜻으로 골랐을 수 있다는 표시. 찾기가 낱말에 맞는 제목이 없어 그 기간의 일정을 모두
     * 내줬을 때 선다({@code ListSchedulesTool}). 서면 바로 하기는 모두 확인 카드가 된다 — "병원 지워 줘"에 치과를 짐작해 묻지 않고 지우지 않게.
     * 남의 글 표시와 달리 카드 닫기나 요약은 막지 않는다.
     */
    private final AtomicBoolean guessed = new AtomicBoolean();

    /**
     * 남이 쓴 글 중 이 턴에 사람이 한 말에 들지 않은 것이 있는가 — 그런 글만 모델에게 새로 가는 남의 글이다. 사람이 "러닝크루 회식 조율 7일 돼"라고
     * 했으면 남이 지은 조율 제목 "회식"은 이미 그 사람의 말에 있어 숨은 지시를 실어 올 수 없다(실측 10-31 auto-poll-clear: 제목 하나로 바로 답하기가
     * 막혔다). 띄어쓰기와 대소문자만 무시하고 글자 그대로 견준다. 빈 글은 세지 않는다.
     *
     * @param said 이 턴에 사람이 한 말({@link ToolContext#turnText}) — 맡긴 에이전트가 받은 일 글이 아니다
     */
    public static boolean newTo(String said, Collection<String> others) {
        String mine = plain(said);
        return others.stream()
                .filter(text -> text != null && !plain(text).isEmpty())
                .anyMatch(text -> !mine.contains(plain(text)));
    }

    private static String plain(String text) {
        return text == null ? "" : SPACES.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** 남의 글을 읽었다. */
    public void mark() {
        marked.set(true);
    }

    public boolean marked() {
        return marked.get();
    }

    /** 대상을 낱말이 아니라 뜻으로 골랐을 수 있다. */
    public void markGuessed() {
        guessed.set(true);
    }

    public boolean guessed() {
        return guessed.get();
    }
}
