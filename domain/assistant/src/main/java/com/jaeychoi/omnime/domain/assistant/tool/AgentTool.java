package com.jaeychoi.omnime.domain.assistant.tool;

/**
 * 에이전트가 쓸 수 있는 일 하나. 앱 화면이 쓰는 유스케이스를 같은 권한 검사로 부른다.
 *
 * <p>저장소를 직접 읽지 않는다 — 앞에서 확인했다고 믿고 id만으로 읽는 메서드를 여기서 쓰면 권한 검사를 건너뛴다.
 * 일정을 바꾸는 도구는 캘린더를 고치지 않고 요청자 앞으로 제안만 만든다.
 *
 * <p>찾지 못했거나 볼 수 없으면 {@link ToolRejectedException#notFound()}를 던진다. 두 경우를 가르지 않는다.
 */
public interface AgentTool {
    ToolSpec spec();

    ToolOutput execute(ToolInput input, ToolContext context);

    /**
     * 제안이나 확인 카드를 만드는 도구인가. 한 응답이 내미는 수의 상한({@link ToolGate})이 이것만 센다 — 보기 도구는 세지 않는다.
     */
    default boolean proposes() {
        return false;
    }

    /**
     * 이 도구의 결과에 늘 다른 사람이 쓴 글(남의 닉네임·하고 싶은 말·근무 바꾸기의 말·남이 지은 이름)이 실릴 수 있는가. 참이면 관문이 결과를 낼 때마다
     * 턴에 오염 표시를 단다({@link TurnTaint}). 결과마다 다르면 {@link ToolOutput#withOthersText}로 밝힌다.
     */
    default boolean surfacesOthersText() {
        return false;
    }

    /**
     * 카드 없이 바로 쓰는 도구가 오염된 턴({@link ToolContext#tainted})에는 바로 쓰지 않고 같은 일을 하는 확인 카드를 내는가. 참이면 관문이 그 턴의
     * 호출을 카드를 만드는 호출로 센다(한 응답의 카드 상한). 카드로 바꾸는 일은 도구 안에서 한다 — 사람이 눌러야 쓴다.
     */
    default boolean cardWhenTainted() {
        return false;
    }

    /**
     * 상한에 닿아 남은 것을 나중에 이어 찾을 수 있는 도구인가 — 날짜·시각 순으로 만드는 묶음 제안({@code propose_creates})만 참이다. 관문이 상한에서
     * 이 도구를 막으면 이번 턴에 "더 있음"을 단다({@link TurnContinuation#more}). 차례 없이 하나씩 만드는 도구는 어디까지 만들었는지 말할 수 없어
     * 거짓이다.
     */
    default boolean continuable() {
        return false;
    }
}
