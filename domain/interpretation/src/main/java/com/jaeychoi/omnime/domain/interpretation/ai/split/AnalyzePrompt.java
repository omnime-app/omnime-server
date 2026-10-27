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
