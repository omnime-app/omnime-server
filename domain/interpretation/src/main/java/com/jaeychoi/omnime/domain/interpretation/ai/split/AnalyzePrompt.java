package com.jaeychoi.omnime.domain.interpretation.ai.split;

/**
 * 일정 하나를 <b>분석해 달라</b>고 하는 지시문(✦ AI 분석). 제목·시각·종류·메모를 읽고 쓸 만한 것을 모두 내민다 — 메모 속
 * 하위 작업(STEPS), 메모가 말하는 다른 일정(NEW), 메모와 어긋나는 제목·시각·장소·종류 고치기(EDIT).
 *
 * <p>글은 2026-09-28 시험 초안({@code prompt-drafts-2026-09-28/analyze.txt})을 옮긴 것이다 — gpt-4.1-mini·gemini-2.5-flash-lite
 * 모두 2/2. 메모가 없는 일정도 분석하므로(2026-09-28 결정) 그때의 한 줄만 더했다. <b>글을 고치면 판 이름을 올린다.</b>
 *
 * <p><b>"2주 뒤"는 이 일정의 날짜로 푼다.</b> 메모 속 상대 날짜는 메모를 적은 맥락, 곧 그 일정을 기준으로 한 말이다 — 누른
 * 때로 풀면 "다음 미팅은 2주 뒤"가 오늘부터 2주가 된다. 지시문의 NEW 줄이 그것을 말한다.
 *
 * <p>영어로 둔다(다른 지시문과 같은 이유). 예시만 한국어다.
 */
final class AnalyzePrompt {

    static final String VERSION = "analyze-2026-09-28";

    private static final String TEXT =
            """
                Read one calendar item and suggest what would help. JSON only:
                {"suggestions":[{"type":"STEPS|NEW|EDIT","confidence":0..1,
                "steps":[str],
                "item":{<same fields as a new item: kind,title,startAt,endAt,allDay,location,dueAt,recurrence,...>},
                "set":{"startAt":iso,"endAt":iso,"location":str,"allDay":bool,"newTitle":str,"kind":str}}]}
                Suggest only what the item's own words support. Never invent.
                STEPS: the notes list several things to do for this item -> sub-tasks in order, a few words each, no dates, at most %d, none that already exist.
                NEW: the notes mention a different event with a date ("다음 미팅은 2주 뒤") -> a new item, resolved against the item's own date when the words are relative to it.
                EDIT: the title, time, place or kind clearly disagrees with the notes ("회의 2시로 바뀜") -> the fix.
                No NOTES: work from the item alone; suggest only what the title clearly supports.
                At most %d suggestions. Nothing useful -> {"suggestions":[]}.
                Example
                ITEM 고객사 미팅 · 2026-09-24 15:00-16:00 · PLAIN
                NOTES A사 견적 다시 보내기. 다음 미팅은 2주 뒤쯤, 발표 자료 준비
                {"suggestions":[{"type":"STEPS","confidence":0.8,"steps":["A사 견적 다시 보내기","발표 자료 준비"]},{"type":"NEW","confidence":0.6,"item":{"kind":"PLAIN","title":"고객사 미팅","startAt":"2026-10-08T15:00+09:00","endAt":"2026-10-08T16:00+09:00"}}]}
                """;

    private AnalyzePrompt() {}

    /**
     * @param maxSteps 더할 수 있는 하위 작업 수 — 남은 자리와 한 번에 나누는 상한 중 작은 것
     * @param maxSuggestions 한 번에 내미는 제안 수({@code interpretation.max-events})
     */
    static String text(int maxSteps, int maxSuggestions) {
        return TEXT.formatted(maxSteps, maxSuggestions);
    }
}
