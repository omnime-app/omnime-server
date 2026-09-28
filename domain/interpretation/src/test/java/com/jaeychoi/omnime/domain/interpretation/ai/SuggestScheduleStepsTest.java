package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

/**
 * 적어 둔 글을 하위 작업으로 나누는 길. <b>해석과 같은 제안 파이프라인을 쓴다</b> — 다른 것은 어떤
 * 지시문으로 부르느냐와 수락할 때 무엇을 하느냐뿐이다.
 */
class SuggestScheduleStepsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<AiRequest> asked = new ArrayList<>();

    @Test
    void makesAnAddStepsProposalPointingAtThatSchedule() {
        ScheduleProposal proposal = suggesting("{\"steps\":[\"시장조사\",\"초안 쓰기\",\"팀장 검토\"]}")
                .suggest(USER_ID, SCHEDULE_ID, "시장조사 먼저 하고 초안 쓴 다음 팀장님 검토");

        assertThat(proposal.type()).isEqualTo(ProposalType.ADD_STEPS);
        assertThat(proposal.targetScheduleIds()).containsExactly(SCHEDULE_ID);
        assertThat(proposal.proposedSteps()).containsExactly("시장조사", "초안 쓰기", "팀장 검토");
    }

    /** 사용자가 눌러 부른 것이라 이미 의사를 지났지만, <b>그 뒤에 나오는 것은 "이대로 넣을까요"다.</b> */
    @Test
    void alwaysWaitsForTheUserToAccept() {
        ScheduleProposal proposal = suggesting("{\"steps\":[\"하나\",\"둘\"]}").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(proposal.reviewReason()).isNotNull();
        assertThat(proposals.findByIdAndUserId(proposal.id(), USER_ID)).isPresent();
    }

    /** 나눌 것이 없는 글은 실제로 있다. 그때 할 말은 제안이 아니라 "나눌 것이 없었어요"다. */
    @Test
    void nothingToSplitIsAnOutcomeNotAnError() {
        assertThatThrownBy(() -> suggesting("{\"steps\":[]}").suggest(USER_ID, SCHEDULE_ID, "회의"))
                .isInstanceOf(NoScheduleFoundException.class);
    }

    /** 깨진 JSON 하나로 잡을 실패시키면 사용자는 무엇을 고쳐 말할지 알 수 없다. 못 읽으면 빈손과 같다. */
    @Test
    void whatCannotBeReadIsTreatedAsNothingToSplit() {
        assertThatThrownBy(() -> suggesting("이건 JSON이 아니다").suggest(USER_ID, SCHEDULE_ID, "긴 메모"))
                .isInstanceOf(NoScheduleFoundException.class);
    }

    /**
     * API가 소유자의 요금제 한도로 막지만 <b>동기화로 들어온 메모는 그보다 길게 저장되어 있을 수 있다.</b> 여기서 한 번 더
     * 자르지 않으면 그런 행 하나가 프롬프트를 얼마든지 늘린다.
     */
    @Test
    void neverSendsMoreOfTheNoteThanTheLimit() {
        String tooLong = "가".repeat(SuggestScheduleSteps.MAX_NOTE_LENGTH + 500);

        suggesting("{\"steps\":[\"하나\"]}").suggest(USER_ID, SCHEDULE_ID, tooLong);

        assertThat(asked).singleElement().satisfies(request -> assertThat(request.text())
                .hasSize(SuggestScheduleSteps.MAX_NOTE_LENGTH));
    }

    /** 상한 안쪽이면 한 글자도 건드리지 않는다. */
    @Test
    void sendsAShortNoteUntouched() {
        String note = "자료 모으고 초안 쓰고 검토 받기";

        suggesting("{\"steps\":[\"하나\"]}").suggest(USER_ID, SCHEDULE_ID, note);

        assertThat(asked).singleElement().satisfies(request -> assertThat(request.text())
                .isEqualTo(note));
    }

    /** 모델이 코드펜스로 감싸 돌려주는 일이 있다. */
    @Test
    void readsAnAnswerWrappedInACodeFence() {
        ScheduleProposal proposal =
                suggesting("```json\n{\"steps\":[\"하나\"]}\n```").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(proposal.proposedSteps()).containsExactly("하나");
    }

    /** 긴 메모를 문장마다 한 줄로 쪼갠 것은 나눠 준 것이 아니라 옮겨 적은 것이다. */
    @Test
    void keepsOnlyAsManyStepsAsTheLimitAllows() {
        String many = "{\"steps\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\",\"10\",\"11\",\"12\"]}";

        assertThat(suggesting(many).suggest(USER_ID, SCHEDULE_ID, "긴 메모").proposedSteps())
                .hasSize(10);
    }

    @Test
    void dropsBlankAndRepeatedSteps() {
        ScheduleProposal proposal =
                suggesting("{\"steps\":[\"초안\",\"  \",\"초안\",\" 검토 \"]}").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(proposal.proposedSteps()).containsExactly("초안", "검토");
    }

    /** 날짜가 없으므로 기준 시각도, 날짜 표도, 시간대도 실리지 않는다 — 그만큼 짧다. */
    @Test
    void asksWithItsOwnShortPrompt() {
        suggesting("{\"steps\":[\"하나\"]}").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(asked).singleElement().satisfies(request -> {
            assertThat(request.systemPrompt()).contains("Break the note into the steps");
            assertThat(request.systemPrompt())
                    .as("하위 작업에는 날이 없다 — 날이 생기면 그것은 그냥 일정 여러 개다")
                    .contains("Steps have no dates");
            assertThat(request.systemPrompt())
                    .as("일정 지시문이 섞이면 모델이 갈림길을 하나 더 만난다")
                    .doesNotContain("Extract calendar events");
            assertThat(request.text()).isEqualTo("긴 메모");
            assertThat(request.imageUrls()).isEmpty();
        });
    }

    /** 저장된 제안은 자기를 만든 지시문을 알고 있어야 한다. */
    @Test
    void recordsWhichPromptProducedIt() {
        ScheduleProposal proposal = suggesting("{\"steps\":[\"하나\"]}").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(proposal.trace().promptVersion()).isEqualTo("schedule-steps-2026-09-22");
    }

    /** 사용량 장부가 이 호출을 누구 몫·어느 지시문으로 적을지. */
    @Test
    void saysWhoseCallItIsAndWithWhichPrompt() {
        suggesting("{\"steps\":[\"하나\",\"둘\"]}").suggest(USER_ID, SCHEDULE_ID, "긴 메모");

        assertThat(asked).singleElement().satisfies(request -> assertThat(request.caller())
                .contains(new AiCaller(USER_ID, StepsPrompt.VERSION)));
        assertThat(asked.getFirst().task()).as("지시문마다 모델이 다르다").isEqualTo(AiTask.SPLIT_STEPS);
    }

    private SuggestScheduleSteps suggesting(String answer) {
        return new SuggestScheduleSteps(
                request -> {
                    asked.add(request);
                    return new AiResponse(answer, "openai/gpt-4.1-mini");
                },
                proposals,
                10,
                new InMemoryScheduleStepsLookup());
    }
}
