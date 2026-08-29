package com.jaeychoi.omnime.domain.interpretation;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/**
 * 입력을 해석해 AI 제안 한 건으로 남긴다. 결과를 그때그때 버리지 않고 저장하므로 AI Inbox가 나중에
 * 다시 열어볼 수 있다.
 *
 * <p>자동 확정 여부는 사용자의 자동화 설정({@link ProposalReviewPolicy})이 정한다. 신뢰도가 사용자의
 * 최소 신뢰도에 못 미치면 자동 모드여도 확인 대상으로 남는다.
 *
 * <p>제목이나 시작 시각을 찾지 못한 결과는 제안이 되지 못하고 {@link NoScheduleFoundException}으로
 * 끝난다. 확인할 수 없는 반쪽짜리 제안을 인박스에 쌓지 않는다.
 */
@RequiredArgsConstructor
public class ScheduleInterpretationService {

    private static final String SYSTEM_PROMPT =
            """
            You extract calendar schedules from multimodal user input.
            Return JSON only with these fields:
            title, startAt, endAt, allDay, location, description, confidence.
            startAt/endAt must be ISO-8601 offset date-time when known.
            allDay must be a boolean.
            confidence must be between 0 and 1.
            Do not invent missing facts.
            """;

    private final AiGateway aiGateway;
    private final ScheduleProposalRepository proposals;
    private final ProposalReviewPolicy reviewPolicy;
    private final ConfirmedScheduleCreator schedules;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public ScheduleProposal interpret(UUID userId, String text, List<URI> imageUrls) {
        List<URI> images = imageUrls == null ? List.of() : imageUrls;
        if ((text == null || text.isBlank()) && images.isEmpty()) {
            throw new InterpretationInputRequiredException();
        }

        InterpretedSchedule interpreted = parse(aiGateway.generate(new AiRequest(SYSTEM_PROMPT, text, images)));
        InterpretationInputKind inputKind =
                images.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
        ProposalReview review = reviewPolicy.review(userId, inputKind, interpreted.confidence());

        ScheduleProposal proposal = ScheduleProposal.pending(
                userId,
                review.belowMinimumConfidence() ? ProposalType.NEEDS_REVIEW : ProposalType.CREATE,
                interpreted.confidence(),
                text,
                interpreted.toDraft());

        if (review.requiresConfirmation()) {
            return proposals.save(proposal);
        }

        ScheduleProposal accepted = proposals.save(proposal.accepted());
        schedules.createFrom(accepted);
        return accepted;
    }

    private InterpretedSchedule parse(String raw) {
        try {
            return objectMapper.readValue(stripCodeFence(raw), InterpretedSchedule.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI returned an invalid schedule response", e);
        }
    }

    private String stripCodeFence(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstNewLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        return trimmed.substring(firstNewLine + 1, lastFence).trim();
    }
}
