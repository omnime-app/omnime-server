package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 적어 둔 글을 <b>하위 작업으로 나눈다.</b> 결과는 {@link ProposalType#ADD_STEPS} 제안 한 건이다.
 *
 * <p><b>해석과 같은 길을 쓴다.</b> 잡에서 꺼내 AI를 부르고 제안을 남기는 모양이 저쪽과 같고, 다른
 * 것은 <b>어떤 지시문으로 부르느냐</b>와 <b>수락할 때 무엇을 하느냐</b>뿐이다. 그래서 워커도,
 * 한도도, 재시도도, 완료 알림도 손대지 않는다.
 *
 * <p><b>언제나 확인을 받는다.</b> 사용자가 버튼을 눌러 부른 것이라 이미 의사를 지났고, 그 뒤에 나오는
 * 것은 "이렇게 나눴어요 — 이대로 넣을까요"다. 확인 없이 넣으면 손으로 적어 둔 것 위에 모델이 지은
 * 줄이 조용히 얹힌다.
 *
 * <p><b>대상을 찾지 않는다.</b> 해석은 모델이 읽어낸 말로 일정을 찾지만, 여기서는 사용자가 그 일정을
 * 열어 놓고 눌렀으므로 잡이 대상을 들고 온다.
 */
@Slf4j
@RequiredArgsConstructor
public class SuggestScheduleSteps {

    private final AiGateway aiGateway;
    private final ScheduleProposalRepository proposals;
    private final int maxSteps;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    /**
     * @throws NoScheduleFoundException 나눌 것이 없을 때. <b>오류가 아니라 결과다</b> — 한 가지 일만
     *     적힌 글은 실제로 있고, 그때 사용자에게 할 말은 제안이 아니라 "나눌 것이 없었어요"다.
     *     잡은 이 예외를 {@code NO_SCHEDULE}로 읽어 <b>재시도하지 않는다</b>: 같은 글을 다시 보내도
     *     같은 답이 나온다.
     */
    public ScheduleProposal suggest(UUID userId, UUID scheduleId, String note) {
        StepsPrompt prompt = new StepsPrompt(maxSteps);
        AiResponse response = aiGateway.generate(new AiRequest(prompt.text(), note, List.of()));
        List<String> steps = parse(response.content());
        if (steps.isEmpty()) {
            throw new NoScheduleFoundException(
                    com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        ScheduleProposal proposal = new ScheduleProposal(
                UuidV7.generate(),
                userId,
                null,
                ProposalType.ADD_STEPS,
                List.of(scheduleId),
                List.of(),
                ProposalStatus.PENDING,
                ProposalReviewReason.AUTOMATION_MODE,
                // 신뢰도는 이 길에서 뜻이 없다. 모델에게 "얼마나 확신하나"를 묻지 않았고, 물어 봐야
                // 사용자가 눌러서 부른 것을 그 수로 막을 이유가 없다. 자리를 비우지 못하므로 1을 둔다.
                1.0,
                false,
                note,
                List.of(),
                ScheduleDraft.empty(),
                steps,
                new InterpretationTrace(StepsPrompt.VERSION, response.model(), response.content()));
        proposals.save(proposal);
        return proposal;
    }

    /**
     * 모델이 코드펜스로 감싸 돌려주는 일이 있어 벗겨 낸다. 읽지 못하면 <b>빈 목록</b>이다 —
     * 부르는 쪽이 "나눌 것이 없었다"와 같이 다룬다. 깨진 JSON 하나 때문에 잡을 실패로 만들면
     * 사용자는 무엇을 고쳐 말해야 할지 알 수 없다.
     */
    private List<String> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper
                    .readValue(stripCodeFence(raw), InterpretedSteps.class)
                    .steps();
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException malformed) {
            log.warn("could not read the suggested steps: {}", malformed.toString());
            return List.of();
        }
    }

    private static String stripCodeFence(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        return trimmed.substring(firstNewLine + 1, lastFence).trim();
    }
}
