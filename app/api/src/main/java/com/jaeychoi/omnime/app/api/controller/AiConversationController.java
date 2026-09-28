package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.AnalyzedScheduleTitles;
import com.jaeychoi.omnime.app.api.controller.spec.AiConversationApiSpec;
import com.jaeychoi.omnime.domain.interpretation.conversation.AiConversationTurn;
import com.jaeychoi.omnime.domain.interpretation.conversation.ListAiConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 지금의 AI 대화(오늘 0시부터, 자정을 넘겨 이어진 대화는 그 앞까지). <b>대화 표는 없다</b> — 요청 하나가 한 턴이고, 사용자가 AI 화면에서 보낸 요청과 "AI 분석" 버튼만 턴이 된다
 * ({@code InterpretationJob#inConversation}). 어디서부터가 지금의 대화인지와 페이지는 {@link ListAiConversation}에 적혀 있다.
 *
 * <p>한 페이지의 조회 수는 턴 수와 무관하다. 턴과 말, 제안, 제안 카드의 곁가지(근거·후보·만들어진 일정·요청 상태·추천)를 페이지
 * 전체로 한 번씩 읽고, 분석 대상의 제목은 분석 턴이 있을 때만 한 번에 읽는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/ai-conversation")
public class AiConversationController implements AiConversationApiSpec {

    private final ListAiConversation listAiConversation;
    private final RequestProposalResponses proposalResponses;
    private final AnalyzedScheduleTitles analyzedScheduleTitles;

    @Override
    @GetMapping
    public CursorPage<AiConversationTurnResponse> today(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(required = false) String cursor) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<AiConversationTurn> page = listAiConversation.today(userId, cursor);
        Map<UUID, List<ScheduleProposalResponse>> proposals = proposalResponses.byRequest(
                userId,
                page.content().stream()
                        .collect(Collectors.toMap(turn -> turn.request().id(), AiConversationTurn::proposals)));
        Map<UUID, String> titles = analyzedScheduleTitles.titlesOf(
                userId,
                page.content().stream()
                        .map(AiConversationTurn::request)
                        .filter(request -> request.purpose() == InterpretationPurpose.ANALYZE)
                        .map(InterpretationJob::targetScheduleId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
        List<AiConversationTurnResponse> content = page.content().stream()
                .map(turn -> AiConversationTurnResponse.from(
                        turn, proposals.get(turn.request().id()), titles))
                .toList();
        return new CursorPage<>(content, page.nextCursor(), page.hasNext());
    }

    /**
     * 대화의 한 턴 — 보낸 말과 그 답. <b>답의 문장은 싣지 않는다.</b> "3개를 찾았어요"·"두 말을 함께 보고"·"일정을 찾지 못했어요"는 앱이
     * 이 값들({@code status}·{@code failureReason}·말 수·제안 수·{@code truncated})로 만든다.
     *
     * <p>다음에 달력 조회의 답({@code view})이 이 자리에 더해진다. 칸을 더하는 것은 깨는 변경이 아니다.
     *
     * @param requestId 요청(잡) id. 기록 상세({@code GET /v1/interpretation-jobs/{id}/detail})와 같은 id다
     * @param status {@code WAITING}이면 앞의 요청을 읽는 동안 모인 말이고, {@code HELD}면 한도를 다 써 붙잡힌 요청이다
     * @param failureReason 제안 없이 끝난 이유({@code NO_SCHEDULE}·{@code FAILED}). 그 밖에는 없다
     * @param resetsAt 한도가 다시 차는 때. {@code HELD}일 때만 있고 보관함 목록의 값과 같다
     * @param messages 보낸 말. 보낸 차례다
     * @param analysis "AI 분석" 버튼으로 보낸 턴의 대상 일정. 그 밖의 턴에는 없다
     * @param truncated 답이 찾은 것이 내민 제안보다 많았다(요청 하나가 낼 수 있는 제안 수의 상한을 넘었다)
     * @param proposals 이 요청이 낳은 제안 전부. 상태를 가리지 않는다 — 수락·거절한 것도 대화에 남은 답이다
     */
    public record AiConversationTurnResponse(
            UUID requestId,
            InterpretationJobStatus status,
            InterpretationFailureReason failureReason,
            Instant resetsAt,
            List<InterpretationMessageResponse> messages,
            AiConversationAnalysisResponse analysis,
            boolean truncated,
            List<ScheduleProposalResponse> proposals) {

        static AiConversationTurnResponse from(
                AiConversationTurn turn, List<ScheduleProposalResponse> proposals, Map<UUID, String> titles) {
            InterpretationJob request = turn.request();
            AiConversationAnalysisResponse analysis = request.purpose() == InterpretationPurpose.ANALYZE
                    ? new AiConversationAnalysisResponse(
                            request.targetScheduleId(), titles.get(request.targetScheduleId()))
                    : null;
            return new AiConversationTurnResponse(
                    request.id(),
                    request.status(),
                    request.failureReason(),
                    turn.resetsAt(),
                    InterpretationMessageResponse.from(request.messages()),
                    analysis,
                    turn.truncated(),
                    proposals);
        }
    }

    /**
     * 분석한 일정. 제목은 <b>지금의</b> 제목이고 부른 사람이 보는 모습이다(함께 편집하는 사람도 같은 제목을 본다). 일정이 지워졌거나 이제
     * 볼 수 없으면 제목이 비어 있다 — 앱은 그때 일정으로 건너가는 길을 그리지 않는다.
     */
    public record AiConversationAnalysisResponse(UUID scheduleId, String title) {}
}
