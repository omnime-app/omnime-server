package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.interpretation.ai.InviteReplies;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

import lombok.extern.slf4j.Slf4j;

/**
 * 참여 답을 Jev에 묻는다 — 길 고르기({@link ChooseRoute})와 <b>따로</b>, 열린 요청이 있을 때만, 길 고르기보다 먼저. 길 고르기 질문들은
 * 요청 목록을 보지 않는다 — 그 상태는 재 보지 않았다(정확도 먼저, 2026-10-23 사용자 정함).
 *
 * <p>질문은 셋이다: 참여 답인가(route-answer), 요청마다 이 답이 그 일정을 가리키나(answer-target), 요청마다 참여·불참(answer-choice).
 * 참여·불참을 요청마다 묻는 것은 섞인 답("토요일은 못 가고 화요일은 갈게")을 카드마다 다른 답으로 내기 위해서다(실측 v2). 상태 글에 오늘과
 * 이번 주를 준다 — "이번 주 거 다"를 풀려면 있어야 한다.
 *
 * <p>대상: 열린 요청이 하나면 그것, 아니면 가리킨다는 확신이 {@link #TARGET_MIN} 이상인 것마다 한 장. 하나도 없으면 고르기 카드. 답은
 * 확신이 {@link #CHOICE_MIN} 아래면 비운다.
 *
 * <p>부르지 못하면(실패·시간 초과) 답이 아닌 것으로 본다 — 지금 길로 가고, 일정 얘기면 지금처럼 만들기·고치기가 된다.
 */
@Slf4j
public final class JevInviteReplies implements InviteReplies {

    /** 한 번에 묻는 요청 수. 시작이 이른 것부터. */
    static final int MAX_INVITES = 10;

    static final double TARGET_MIN = 0.7;
    static final double CHOICE_MIN = 0.7;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("HH:mm");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final OpenInvites invites;
    private final DecisionGateway decisions;
    private final PromptSource prompts;
    /** 참여 답으로 볼 확신의 하한. 실측: 참여 답 아닌 말의 최댓값 0.28, "다음에 갈게" 0.65 → 0.6. */
    private final double answerMin;

    public JevInviteReplies(OpenInvites invites, DecisionGateway decisions, PromptSource prompts, double answerMin) {
        this.invites = invites;
        this.decisions = decisions;
        this.prompts = prompts;
        this.answerMin = answerMin;
    }

    @Override
    public Optional<Reply> read(UUID userId, String message, ZonedDateTime now, boolean automatic) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        List<OpenInvites.Invite> open = invites.of(userId);
        if (open.isEmpty()) {
            return Optional.empty();
        }
        List<OpenInvites.Invite> asked = open.subList(0, Math.min(open.size(), MAX_INVITES));
        try {
            return decided(userId, message, now, automatic, asked);
        } catch (RuntimeException failed) {
            log.warn("invite reply decision skipped: {}", failed.toString());
            return Optional.empty();
        }
    }

    private Optional<Reply> decided(
            UUID userId, String message, ZonedDateTime now, boolean automatic, List<OpenInvites.Invite> asked) {
        PromptCatalog catalog = prompts.current();
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put(
                "route_answer",
                new DecisionQuestion.YesNo(catalog.text("route-answer").strip()));
        for (int i = 0; i < asked.size(); i++) {
            String event = line(asked.get(i), now);
            questions.put(
                    "target_i" + (i + 1),
                    new DecisionQuestion.YesNo(catalog.text("answer-target", Map.of("event", event))
                            .strip()));
            questions.put(
                    "choice_i" + (i + 1), ChooseRoute.choiceOf(catalog.text("answer-choice", Map.of("event", event))));
        }
        String version = String.join(
                "+",
                catalog.version("route-answer"),
                catalog.version("answer-target"),
                catalog.version("answer-choice"));
        Decision decision = decisions.decide(new DecisionRequest(
                state(message, now, asked), questions, Optional.of(new AiCaller(userId, version, automatic))));

        double yes = decision.answer("route_answer")
                .map(answer -> answer.yes() == null ? 0 : answer.yes())
                .orElse(0.0);
        if (yes < answerMin) {
            return Optional.empty();
        }
        List<Answered> answered = new ArrayList<>();
        List<String> readAnswers = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            String key = "i" + (i + 1);
            String answer = decision.answer("choice_" + key)
                    .filter(found -> found.confidence() >= CHOICE_MIN)
                    .map(Decision.Answer::choice)
                    .filter(choice -> "JOIN".equals(choice) || "DECLINE".equals(choice))
                    .orElse(null);
            readAnswers.add(answer);
            boolean pointed = asked.size() == 1
                    || decision.answer("target_" + key)
                            .map(found -> found.yes() != null && found.yes() >= TARGET_MIN)
                            .orElse(false);
            if (pointed) {
                answered.add(new Answered(asked.get(i), answer));
            }
        }
        String common = readAnswers.stream().distinct().count() == 1 ? readAnswers.getFirst() : null;
        return Optional.of(new Reply(
                List.copyOf(answered), asked, common, yes, version, decision.model(), trace(decision, asked)));
    }

    /** 실측과 같은 모양의 상태 글 — 오늘·이번 주, 요청 목록(i1…), 그리고 글. */
    static String state(String message, ZonedDateTime now, List<OpenInvites.Invite> asked) {
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        StringBuilder state = new StringBuilder("today=")
                .append(DAY.format(today))
                .append(' ')
                .append(today.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH))
                .append(", this week=")
                .append(DAY.format(monday))
                .append("..")
                .append(DAY.format(monday.plusDays(6)))
                .append("\ninvites:\n");
        for (int i = 0; i < asked.size(); i++) {
            state.append('i')
                    .append(i + 1)
                    .append(' ')
                    .append(line(asked.get(i), now))
                    .append('\n');
        }
        return state.append("message: ").append(message).toString();
    }

    /** {@code 러닝 크루 · 한강 10km · 2026-10-25 Sat 07:00} — 사용자 시간대로. 종일이면 시각이 없다. */
    static String line(OpenInvites.Invite invite, ZonedDateTime now) {
        ZonedDateTime at = invite.startAt().atZoneSameInstant(now.getZone());
        String day = DAY.format(at) + ' ' + at.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        String team = invite.teamName() == null || invite.teamName().isBlank() ? "" : invite.teamName() + " · ";
        return team + invite.title() + " · " + day + (invite.allDay() ? "" : ' ' + AT.format(at));
    }

    private static String trace(Decision decision, List<OpenInvites.Invite> asked) {
        ObjectNode root = JSON.createObjectNode();
        decision.answers().forEach((key, answer) -> {
            ObjectNode node = root.putObject(key);
            if (answer.choice() != null) {
                node.put("choice", answer.choice());
            }
            node.put("confidence", answer.confidence());
            if (answer.yes() != null) {
                node.put("yes", answer.yes());
            }
        });
        ObjectNode ids = root.putObject("invites");
        for (int i = 0; i < asked.size(); i++) {
            ids.put("i" + (i + 1), asked.get(i).scheduleId().toString());
        }
        return root.toString();
    }
}
