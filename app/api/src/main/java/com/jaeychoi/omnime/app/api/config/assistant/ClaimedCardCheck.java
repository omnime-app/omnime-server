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
 */
public final class ClaimedCardCheck implements AnswerCheck {
    private static final Pattern CLAIMS_A_CARD = Pattern.compile("제안했|아래 카드|카드에서 확인");

    static final String CORRECTION =
            "(server check) Your answer mentions a card, but no propose_ tool made one in this turn. "
                    + "If the user asked for something that needs a card, call the propose_ tool now. Otherwise answer again "
                    + "without mentioning a card or a proposal.";

    @Override
    public Optional<String> correctionOf(String answer, List<RunTrail.Produced> madeThisRun) {
        boolean madeACard = madeThisRun.stream()
                .anyMatch(item -> item.kind().equals(AssistantKinds.PROPOSAL)
                        || item.kind().equals(AssistantKinds.ACTION));
        return !madeACard && CLAIMS_A_CARD.matcher(answer).find() ? Optional.of(CORRECTION) : Optional.empty();
    }
}
