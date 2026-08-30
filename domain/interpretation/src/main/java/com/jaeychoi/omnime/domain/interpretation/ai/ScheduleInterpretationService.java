package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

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

    /** 앱에서 곧바로 들어온 입력. 출처는 모달리티에서 유도한다. */
    public ScheduleProposal interpret(UUID userId, String text, List<URI> imageUrls) {
        return interpret(userId, text, imageUrls, null);
    }

    /**
     * 출처를 밖에서 정한 해석. 메신저에서 온 메시지는 같은 텍스트라도 자동화 설정이 다르므로, 무엇을
     * 넣었는지(모달리티)와 어디서 왔는지({@link InterpretationSource})를 갈라서 받는다.
     *
     * <p>{@code source}가 {@code null}이면 직접 입력으로 보고 모달리티에서 유도한다 — 출처를 넘기지 않는
     * 호출부는 예전과 똑같이 동작한다. 모달리티 판정은 예나 지금이나 이미지 유무 하나다.
     */
    public ScheduleProposal interpret(UUID userId, String text, List<URI> imageUrls, InterpretationSource source) {
        List<URI> images = imageUrls == null ? List.of() : imageUrls;
        if ((text == null || text.isBlank()) && images.isEmpty()) {
            throw new InterpretationInputRequiredException();
        }

        InterpretedSchedule interpreted = parse(aiGateway.generate(new AiRequest(SYSTEM_PROMPT, text, images)));
        InterpretationInputKind inputKind =
                images.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
        InterpretationSource origin = source != null ? source : InterpretationSource.direct(inputKind);
        ProposalReview review = reviewPolicy.review(userId, origin, interpreted.confidence());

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
        // 자동 확정은 사용자가 카테고리를 고를 기회 없이 지나가므로 무카테고리로 만든다. 서버가
        // 대신 골라주지 않는다 — 사용자는 나중에 일정을 고쳐 카테고리를 붙일 수 있다.
        schedules.createFrom(accepted, null);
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
