package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.Map;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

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
 * <p>영어로 둔다(다른 지시문과 같은 이유). 예시만 한국어다. 글은 {@code prompts/analyze.txt}다({@link SplitPrompts}와 같다).
 */
final class AnalyzePrompt {

    static final String VERSION = PromptCatalog.bundled().version("analyze");

    private AnalyzePrompt() {}

    /**
     * @param maxSteps 더할 수 있는 하위 작업 수 — 남은 자리와 한 번에 나누는 상한 중 작은 것
     * @param maxSuggestions 한 번에 내미는 제안 수({@code interpretation.max-events})
     */
    static String text(int maxSteps, int maxSuggestions) {
        return PromptCatalog.bundled().text("analyze", Map.of("maxSteps", maxSteps, "maxSuggestions", maxSuggestions));
    }
}
