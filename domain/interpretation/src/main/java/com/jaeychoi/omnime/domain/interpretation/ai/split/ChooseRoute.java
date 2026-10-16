package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

import lombok.extern.slf4j.Slf4j;

/**
 * AI 가르기 앞의 길 고르기(2026-10-16 해석 파이프라인 재구조화 3단계). 보기 고르기 모델({@link DecisionGateway}, 지금은 Jev)에게 한 번에 묻는다 — 할 일(보기·추가·변경·없음),
 * 섞였나, 앞 대화의 몇 번인가. <b>하나뿐이고 확신이 서면 AI 가르기를 건너뛰고</b> 말 전부를 한 조각으로 그 할 일에 보낸다. 그 밖(섞임·확신
 * 낮음·실패)은 지금처럼 AI 가르기로 간다 — 보기 고르기 모델은 글을 만들지 못해 조각을 자를 수 없다.
 *
 * <p>시험(125문장): 확신 0.7 이상·섞이지 않음이면 100개(80%)가 건너뛰고 그중 틀린 것 1개("보고서 다 끝냈어" → 변경, 변경 지시문이
 * "바꿀 것 없음"을 내서 결과는 같음). "할 일 없음"은 확신이 아주 높을 때만 믿는다 — 틀린 "없음"은 일정을 잃는다.
 *
 * <p><b>추가면 유형과 반복도 함께 묻는다</b>(같은 호출, 4단계). 유형을 확신하면 그 유형의 짧은 추가 지시문으로 간다(1,372 → 302~591토큰,
 * 시험 41/43으로 지금과 같음). 모르면 지금 추가 지시문.
 *
 * <p>방 묶음은 "일정 얘기인가" 하나만 묻는다. 아니라고 확신하면 AI 가르기 없이 끝내고, 그 밖은 AI 가르기(단톡 규칙)로 간다. 시험
 * 20묶음: 잡담 0.29 이하, 일정 0.68 이상.
 */
@Slf4j
public class ChooseRoute {

    static final String VIEW = "VIEW";
    static final String CREATE = "CREATE";
    static final String MODIFY = "MODIFY";
    static final String NONE = "NONE";

    private static final Pattern EARLIER_NUMBER = Pattern.compile("\\[(\\d+)]");

    private final DecisionGateway decisions;
    private final Thresholds thresholds;

    public ChooseRoute(DecisionGateway decisions, Thresholds thresholds) {
        this.decisions = decisions;
        this.thresholds = thresholds;
    }

    /**
     * @param actionMin 할 일(보기·추가·변경)을 믿는 확신
     * @param noneMin "할 일 없음"을 믿는 확신 — 틀리면 일정을 잃으므로 더 높다
     * @param mixedMax 섞였을 확률이 이 아래여야 한 조각으로 본다
     * @param earlierMin 앞 대화 번호를 믿는 확신
     * @param roomDropBelow 방 묶음이 일정 얘기일 확률이 이 아래면 끝낸다
     * @param kindMin 추가할 것의 유형을 믿는 확신 — 믿으면 유형 전용 추가 지시문으로 간다
     */
    public record Thresholds(
            double actionMin,
            double noneMin,
            double mixedMax,
            double earlierMin,
            double roomDropBelow,
            double kindMin) {}

    /**
     * 고른 길.
     *
     * @param job 보기·추가·변경, 또는 할 일 없음({@link #NONE})
     * @param ref 앞 대화의 번호. 가리키지 않았거나 확신이 낮으면 비어 있다
     * @param kind 추가할 것의 유형(PLAIN · TODO · CHALLENGE · ANNIVERSARY · ITINERARY). 추가가 아니거나 확신이 낮으면 비어 있다
     * @param repeats 반복한다고 말했나(유형 전용 추가 지시문에 반복 규칙을 붙인다)
     * @param versions 물은 질문 글의 판들(기록에 함께 남는다)
     */
    record Decided(String job, Integer ref, String kind, boolean repeats, String model, List<String> versions) {}

    private static final List<String> KINDS = List.of("PLAIN", "TODO", "CHALLENGE", "ANNIVERSARY", "ITINERARY");

    /**
     * 앱·공유하기의 말. 고르지 못하면 비어 있다 — AI 가르기로 간다.
     *
     * @param input 말 전부(INPUT 줄들)
     * @param earlier 앞 대화 블록. 없으면 빈 글
     */
    Optional<Decided> decide(PromptCatalog prompts, String input, String earlier, AiCaller caller) {
        try {
            return decided(prompts, input, earlier, caller);
        } catch (RuntimeException failed) {
            log.warn("route decision skipped, falling back to the router: {}", failed.toString());
            return Optional.empty();
        }
    }

    /** 방 묶음이 일정 얘기가 아니라고 확신하는가. 부르지 못하면 아니다(AI 가르기로 간다). */
    boolean roomIsSmallTalk(PromptCatalog prompts, String bundle, AiCaller caller) {
        try {
            String version = prompts.version("route-relevant");
            Decision decision = decisions.decide(new DecisionRequest(
                    bundle,
                    Map.of(
                            "relevant",
                            new DecisionQuestion.YesNo(
                                    prompts.text("route-relevant").strip())),
                    Optional.of(withPrompt(caller, version))));
            double yes = decision.answer("relevant").orElseThrow().yes();
            return yes < thresholds.roomDropBelow();
        } catch (RuntimeException failed) {
            log.warn("room relevance decision skipped: {}", failed.toString());
            return false;
        }
    }

    private Optional<Decided> decided(PromptCatalog prompts, String input, String earlier, AiCaller caller) {
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put("action", choiceOf(prompts.text("route-action")));
        questions.put(
                "mixed", new DecisionQuestion.YesNo(prompts.text("route-mixed").strip()));
        questions.put("kind", choiceOf(prompts.text("route-kind")));
        questions.put(
                "repeat",
                new DecisionQuestion.YesNo(prompts.text("route-repeat").strip()));
        List<String> numbers = numbersIn(earlier);
        List<String> versions = new ArrayList<>(List.of(
                prompts.version("route-action"),
                prompts.version("route-mixed"),
                prompts.version("route-kind"),
                prompts.version("route-repeat")));
        if (!numbers.isEmpty()) {
            DecisionQuestion.Choice base = choiceOf(prompts.text("route-earlier"));
            Map<String, String> options = new LinkedHashMap<>();
            numbers.forEach(number -> options.put(number, null));
            options.putAll(base.options());
            questions.put("earlier", new DecisionQuestion.Choice(base.instructions(), options));
            versions.add(prompts.version("route-earlier"));
        }
        String state = (earlier.isBlank() ? "" : earlier.strip() + "\n") + "INPUT: " + input.strip();
        Decision decision = decisions.decide(
                new DecisionRequest(state, questions, Optional.of(withPrompt(caller, String.join("+", versions)))));
        Decision.Answer action = decision.answer("action").orElseThrow();
        double mixed = decision.answer("mixed").orElseThrow().yes();
        if (mixed >= thresholds.mixedMax()) {
            return Optional.empty();
        }
        String job = action.choice();
        boolean sure = NONE.equals(job)
                ? action.confidence() >= thresholds.noneMin()
                : action.confidence() >= thresholds.actionMin();
        if (!sure || !List.of(VIEW, CREATE, MODIFY, NONE).contains(job)) {
            return Optional.empty();
        }
        Integer ref = decision.answer("earlier")
                .filter(answer -> answer.confidence() >= thresholds.earlierMin())
                .map(Decision.Answer::choice)
                .filter(choice -> choice.chars().allMatch(Character::isDigit))
                .map(Integer::valueOf)
                .orElse(null);
        String kind = CREATE.equals(job)
                ? decision.answer("kind")
                        .filter(answer -> answer.confidence() >= thresholds.kindMin())
                        .map(Decision.Answer::choice)
                        .filter(KINDS::contains)
                        .orElse(null)
                : null;
        boolean repeats = decision.answer("repeat")
                .map(answer -> answer.yes() != null && answer.yes() >= 0.5)
                .orElse(false);
        return Optional.of(new Decided(job, ref, kind, repeats, decision.model(), List.copyOf(versions)));
    }

    /** 질문 글 파일: 질문 글, 그다음 {@code ---} 한 줄, 그 아래 보기 한 줄씩("이름: 설명"). */
    static DecisionQuestion.Choice choiceOf(String text) {
        int split = text.indexOf("\n---\n");
        if (split < 0) {
            throw new IllegalStateException("a choice question needs options below ---");
        }
        Map<String, String> options = new LinkedHashMap<>();
        for (String line : text.substring(split + 5).split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new IllegalStateException("an option line needs a name: " + line);
            }
            options.put(
                    line.substring(0, colon).strip(), line.substring(colon + 1).strip());
        }
        return new DecisionQuestion.Choice(text.substring(0, split).strip(), options);
    }

    private static List<String> numbersIn(String earlier) {
        List<String> numbers = new ArrayList<>();
        Matcher matcher = EARLIER_NUMBER.matcher(earlier);
        while (matcher.find()) {
            if (!numbers.contains(matcher.group(1))) {
                numbers.add(matcher.group(1));
            }
        }
        return numbers;
    }

    private static AiCaller withPrompt(AiCaller caller, String version) {
        return new AiCaller(caller.userId(), version, caller.automatic());
    }
}
