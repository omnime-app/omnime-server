package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /** 글 안의 종류 단락. {@code @kind TODO} 한 줄부터 다음 {@code @kind}나 {@code @end}까지. */
    private static final Pattern SECTION = Pattern.compile("@kind (\\w+)\n(.*?)(?=@kind |@end\n)", Pattern.DOTALL);

    private AnalyzePrompt() {}

    /**
     * 그 일정의 종류 단락만 남긴 글(2026-10-16 5-1). 공통 머리와 {@code @end} 뒤는 늘 남는다 — 판 하나에 다섯 종류가 들어 있어 "후보로
     * 올리고 켜기 · 되돌리기"가 판 하나로 된다. 모르는 종류는 일정(PLAIN) 단락이다. 단락이 없는 판(예전 판)은 그대로다.
     *
     * @param kind 분석할 일정의 성격({@code PLAIN} · {@code TODO} · …)
     * @param maxSteps 더할 수 있는 하위 작업 수 — 남은 자리와 한 번에 나누는 상한 중 작은 것
     * @param maxSuggestions 한 번에 내미는 제안 수({@code interpretation.max-events})
     */
    static String text(PromptCatalog prompts, String kind, int maxSteps, int maxSuggestions) {
        String text = prompts.text("analyze", Map.of("maxSteps", maxSteps, "maxSuggestions", maxSuggestions));
        int first = text.indexOf("@kind ");
        int end = text.indexOf("@end\n");
        if (first < 0 || end < first) {
            return text;
        }
        Map<String, String> sections = new HashMap<>();
        Matcher matcher = SECTION.matcher(text.substring(first, end + "@end\n".length()));
        while (matcher.find()) {
            sections.put(matcher.group(1), matcher.group(2));
        }
        String section = sections.getOrDefault(kind == null ? "PLAIN" : kind, sections.getOrDefault("PLAIN", ""));
        return text.substring(0, first) + section + text.substring(end + "@end\n".length());
    }

    /**
     * 그 종류 단락만(에이전트가 말의 끝에 싣는다). 지시문 머리의 JSON 모양은 에이전트에게 쓸모가 없다 — 에이전트는 도구로 낸다.
     * 단락이 없는 판이면 빈 글이다.
     */
    static String section(PromptCatalog prompts, String kind, int maxSteps, int maxSuggestions) {
        String text = prompts.text("analyze", Map.of("maxSteps", maxSteps, "maxSuggestions", maxSuggestions));
        int first = text.indexOf("@kind ");
        int end = text.indexOf("@end\n");
        if (first < 0 || end < first) {
            return "";
        }
        Map<String, String> sections = new HashMap<>();
        Matcher matcher = SECTION.matcher(text.substring(first, end + "@end\n".length()));
        while (matcher.find()) {
            sections.put(matcher.group(1), matcher.group(2));
        }
        return sections.getOrDefault(kind == null ? "PLAIN" : kind, sections.getOrDefault("PLAIN", ""));
    }
}
