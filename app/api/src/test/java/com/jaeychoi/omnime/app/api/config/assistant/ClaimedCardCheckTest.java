package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.jaeychoi.omnime.domain.assistant.tool.RunTrail;

class ClaimedCardCheckTest {
    private final ClaimedCardCheck check = new ClaimedCardCheck();

    @ParameterizedTest
    @ValueSource(strings = {"다음 주 화요일 필라테스를 제안했어요. 아래 카드에서 확인해 주세요.", "아래 카드를 누르면 모임을 지워요.", "카드에서 확인하면 넣어요."})
    void aCardThatWasNeverMadeIsAskedAgain(String answer) {
        assertThat(check.correctionOf(answer, List.of())).contains(ClaimedCardCheck.CORRECTION);
    }

    @Test
    void aCardThatWasMadeLetsTheAnswerGo() {
        String answer = "필라테스를 제안했어요. 아래 카드에서 확인해 주세요.";

        assertThat(check.correctionOf(
                        answer, List.of(new RunTrail.Produced(AssistantKinds.PROPOSAL, UUID.randomUUID()))))
                .isEmpty();
        assertThat(check.correctionOf(answer, List.of(new RunTrail.Produced(AssistantKinds.ACTION, UUID.randomUUID()))))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "몇 시인지 알려 주시면 제안할게요.",
                "제안하지 못했어요. 그런 일정을 찾지 못했어요.",
                "기다리는 카드는 제안 시트에서 볼 수 있어요.",
                "다음 주에 일정이 두 개 있어요."
            })
    void wordsThatDoNotClaimACardPass(String answer) {
        assertThat(check.correctionOf(answer, List.of())).isEmpty();
    }

    /** 실측 10-31: 도구 없이 "기억할게요" — 기억하는 곳이 없다. 일정을 바꾸는 도구로 다시 하게 한다. */
    @ParameterizedTest
    @ValueSource(strings = {"알겠어요. 결혼기념일은 2019년부터 세는 것으로 기억할게요.", "네, 기억해 둘게요.", "앞으로 그렇게 기억하겠습니다."})
    void aPromiseToRememberWithNoToolIsAskedAgain(String answer) {
        assertThat(check.correctionOf(answer, List.of())).contains(ClaimedCardCheck.REMEMBER_CORRECTION);
    }

    @Test
    void aPromiseToRememberAfterACardLetsTheAnswerGo() {
        assertThat(check.correctionOf(
                        "2019년부터로 바꾸는 카드를 만들었어요. 기억해 둘게요.",
                        List.of(new RunTrail.Produced(AssistantKinds.PROPOSAL, UUID.randomUUID()))))
                .isEmpty();
    }
}
