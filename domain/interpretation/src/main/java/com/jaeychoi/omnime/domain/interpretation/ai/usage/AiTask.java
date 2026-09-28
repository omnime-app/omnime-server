package com.jaeychoi.omnime.domain.interpretation.ai.usage;

/**
 * 어느 지시문으로 부르는 호출인지. <b>지시문마다 쓸 모델이 다르다</b> — 2026-09-28 시험에서 가르기는 gemini가, 새 일정 만들기는
 * gpt-4.1-mini가 확실히 나았다. 모델 목록은 설정({@code ai.tasks.<이름>.models})이 이 값으로 고른다.
 *
 * <p>판 이름({@link AiCaller#prompt()})과 다르다. 판은 지시문 글이 바뀔 때마다 바뀌지만, 이것은 그 지시문이 <b>하는 일</b>이라
 * 설정의 열쇠로 오래 간다.
 */
public enum AiTask {
    /** 메모를 하위 작업으로 나눈다. */
    SPLIT_STEPS("split-steps"),
    /** 말을 할 일별 조각으로 자른다(가르기). */
    ROUTE("route"),
    /** 새 일정을 성격에 맞게 만든다. */
    CREATE("create"),
    /** 있는 일정을 바꾸거나 지우거나 하위 작업을 고친다. */
    MODIFY("modify"),
    /** 달력에 물은 말을 찾기 조건으로 옮긴다(보기). 일정은 서버가 찾는다. */
    VIEW("view"),
    /** 있는 일정 하나를 읽어 하위 작업·메모 속 다른 일정·고칠 것을 제안한다. */
    ANALYZE("analyze");

    private final String key;

    AiTask(String key) {
        this.key = key;
    }

    /** 설정에 적는 이름. */
    public String key() {
        return key;
    }
}
