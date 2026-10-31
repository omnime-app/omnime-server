package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.AnswerCheck;
import com.jaeychoi.omnime.domain.assistant.tool.RunTrail;

/**
 * "제안했어요·아래 카드에서 확인해 주세요"라고 말했는데 이 실행이 카드(제안·확인 카드)를 하나도 만들지 않았으면 다시 묻는다. 사용자는 없는
 * 카드를 찾게 된다(실측 10-28: 시각 이어받기 문항에서 도구를 부르지 않고 "제안했어요"라고 답함).
 *
 * <p>카드를 말하는 글은 지시문이 정해 둔 말이라 몇 가지로 좁다. "제안하지 못했어요"·"제안 시트에서" 같은 말은 걸리지 않는다.
 *
 * <p><b>"기억할게요"도 같은 거짓 약속이다</b> — Omni는 대화 밖에 아무것도 기억하지 않는다. 일정에 대한 사실("결혼기념일은 2019년부터 센 거야")에
 * 도구 없이 "2019년부터 세는 것으로 기억할게요"라고 답했다(실측 10-31). 카드를 만들지 않은 채 기억을 약속하면 일정을 바꾸는 도구로 다시 하게 한다.
 */
public final class ClaimedCardCheck implements AnswerCheck {
    private static final Pattern CLAIMS_A_CARD = Pattern.compile("제안했|아래 카드|카드에서 확인");

    static final String CORRECTION =
            "(server check) Your answer mentions a card, but no propose_ tool made one in this turn. "
                    + "If the user asked for something that needs a card, call the propose_ tool now. Otherwise answer again "
                    + "without mentioning a card or a proposal.";

    private static final Pattern PROMISES_TO_REMEMBER =
            Pattern.compile("기억할게|기억하겠|기억해\\s*(둘게|두겠|놓을게|놓겠|드릴게)|기억해\\s*둘\\s*게");

    static final String REMEMBER_CORRECTION =
            "(server check) Your answer promises to remember something, but nothing is kept between conversations"
                    + " unless a tool saves it. A fact the user tells about a schedule (since which year it counts, its"
                    + " day, its place) is a change to that schedule: make it now with the tool that changes schedules."
                    + " Otherwise answer again without promising to remember.";

    @Override
    public Optional<String> correctionOf(String answer, List<RunTrail.Produced> madeThisRun) {
        boolean madeACard = madeThisRun.stream()
                .anyMatch(item -> item.kind().equals(AssistantKinds.PROPOSAL)
                        || item.kind().equals(AssistantKinds.ACTION));
        if (madeACard) {
            return Optional.empty();
        }
        if (CLAIMS_A_CARD.matcher(answer).find()) {
            return Optional.of(CORRECTION);
        }
        return PROMISES_TO_REMEMBER.matcher(answer).find() ? Optional.of(REMEMBER_CORRECTION) : Optional.empty();
    }
}
