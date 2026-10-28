package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

/**
 * ✦ AI 분석의 종류별 규칙({@code prompts/analyze.txt}의 {@code @kind} 단락). 분석 에이전트가 말 끝에 그 일정의 종류 단락을 싣는다 — 판 하나에
 * 다섯 종류가 들어 있어 "후보로 올리고 켜기 · 되돌리기"가 판 하나로 된다. <b>글을 고치면 판 이름을 올린다.</b>
 *
 * <p><b>"2주 뒤"는 이 일정의 날짜로 푼다.</b> 메모 속 상대 날짜는 메모를 적은 맥락, 곧 그 일정을 기준으로 한 말이다.
 */
final class AnalyzePrompt {

    /** 글 안의 종류 단락. {@code @kind TODO} 한 줄부터 다음 {@code @kind}나 {@code @end}까지. */
    private static final Pattern SECTION = Pattern.compile("@kind (\\w+)\n(.*?)(?=@kind |@end\n)", Pattern.DOTALL);

    private AnalyzePrompt() {}

    /**
     * 분석 에이전트가 말 끝에 싣는 규칙 — 공통 머리(제안 종류마다 도구·상한)와 그 종류 단락. 모르는 종류는 일정(PLAIN) 단락이다.
     *
     * @param kind 분석할 일정의 성격({@code PLAIN} · {@code TODO} · …)
     * @param maxSteps 더할 수 있는 하위 작업 수 — 남은 자리와 한 번에 나누는 상한 중 작은 것
     * @param maxSuggestions 한 번에 내미는 제안 수({@code interpretation.max-events})
     */
    static String section(PromptCatalog prompts, String kind, int maxSteps, int maxSuggestions) {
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
        return text.substring(0, first) + section;
    }
}
