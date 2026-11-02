package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.AnalyzedScheduleViews;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.app.api.controller.AiActionController.AiActionResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.app.api.controller.spec.AiConversationApiSpec;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.interpretation.conversation.AiConversationTurn;
import com.jaeychoi.omnime.domain.interpretation.conversation.ListAiConversation;
import com.jaeychoi.omnime.domain.interpretation.conversation.RoomTurnAudience;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewReply;
import com.jaeychoi.omnime.domain.interpretation.view.ListViewMatches;
import com.jaeychoi.omnime.domain.interpretation.view.NumberedEntry;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 지금의 AI 대화(오늘 0시부터, 자정을 넘겨 이어진 대화는 그 앞까지). <b>대화 표는 없다</b> — 요청 하나가 한 턴이고, 사용자가 AI 화면에서 보낸 요청과 "AI 분석" 버튼만 턴이 된다
 * ({@code InterpretationJob#inConversation}). 어디서부터가 지금의 대화인지와 페이지는 {@link ListAiConversation}에 적혀 있다.
 *
 * <p>한 페이지의 조회 수는 턴 수와 무관하다. 턴과 말, 제안, 제안 카드의 곁가지(근거·후보·만들어진 일정·요청 상태·추천)를 페이지
 * 전체로 한 번씩 읽고, 분석 대상의 제목은 분석 턴이 있을 때만 한 번에 읽는다. 달력에 물은 말의 답은 답 전부와 그 줄들의 지금 모습을
 * 한 번씩 읽는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/ai-conversation")
public class AiConversationController implements AiConversationApiSpec {

    private final ListAiConversation listAiConversation;
    private final RequestProposalResponses proposalResponses;
    private final AnalyzedScheduleViews analyzedScheduleViews;
    private final ListViewMatches listViewMatches;
    private final JobAnswers jobAnswers;
    private final PendingActions pendingActions;
    private final ConversationRooms rooms;

    @Override
    @GetMapping
    public CursorPage<AiConversationTurnResponse> today(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(required = false) String cursor) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        // 모임 방 턴은 진행 중인 모임의 멤버에게, 연동한 사람과 차단 사이가 아닐 때만(2026-10-28 Q1).
        Map<UUID, TeamCard> teams = rooms.teamsOf(userId);
        Set<UUID> hidden = teams.isEmpty() ? Set.of() : rooms.hiddenFrom(userId);
        CursorPage<AiConversationTurn> page =
                listAiConversation.recent(userId, cursor, new RoomTurnAudience(teams.keySet(), hidden));
        List<AiConversationTurn> own = page.content().stream()
                .filter(turn -> turn.request().roomOrigin() == null)
                .toList();
        Map<UUID, List<ScheduleProposalResponse>> proposals = proposalResponses.byRequest(
                userId,
                own.stream().collect(Collectors.toMap(turn -> turn.request().id(), AiConversationTurn::proposals)));
        Map<UUID, Schedule> analyzed = analyzedScheduleViews.seenBy(
                userId,
                own.stream()
                        .map(AiConversationTurn::request)
                        .filter(request -> request.purpose() == InterpretationPurpose.ANALYZE)
                        .map(InterpretationJob::targetScheduleId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
        List<UUID> requestIds = own.stream().map(turn -> turn.request().id()).toList();
        Map<UUID, String> answers = jobAnswers.answersOf(userId, requestIds);
        Map<UUID, List<PendingAction>> actions = pendingActions.ofRequests(userId, requestIds);
        Map<UUID, List<PendingAction>> closedActions = pendingActions.closedBy(userId, requestIds);
        Map<UUID, String> resolvers = resolverNames(page.content(), userId, hidden);
        List<AiConversationTurnResponse> content = page.content().stream()
                .map(turn -> turn.request().roomOrigin() == null
                        ? AiConversationTurnResponse.from(
                                turn,
                                proposals.get(turn.request().id()),
                                analyzed,
                                answers.get(turn.request().id()),
                                actions.getOrDefault(turn.request().id(), List.of()).stream()
                                        .map(action -> AiActionResponse.from(action, pendingActions))
                                        .toList(),
                                closedActions.getOrDefault(turn.request().id(), List.of()).stream()
                                        .map(AiConversationClosedActionResponse::from)
                                        .toList())
                        : AiConversationTurnResponse.room(
                                turn, teams.get(turn.request().roomOrigin().teamId()), resolvers))
                .toList();
        return new CursorPage<>(content, page.nextCursor(), page.hasNext());
    }

    /** 방 턴의 모임 제안을 처리한 멤버의 이름. 나와 차단 사이면 싣지 않는다(앱은 "멤버가 …"로 그린다). */
    private Map<UUID, String> resolverNames(List<AiConversationTurn> turns, UUID userId, Set<UUID> hidden) {
        Map<UUID, UUID> resolvedBy = new HashMap<>();
        turns.stream()
                .filter(turn -> turn.request().roomOrigin() != null)
                .flatMap(turn -> turn.proposals().stream())
                .filter(proposal -> proposal.team().resolvedBy() != null)
                .filter(proposal -> !hidden.contains(proposal.team().resolvedBy()))
                .forEach(proposal ->
                        resolvedBy.put(proposal.id(), proposal.team().resolvedBy()));
        if (resolvedBy.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = rooms.namesOf(Set.copyOf(resolvedBy.values()));
        Map<UUID, String> byProposal = new HashMap<>();
        resolvedBy.forEach((proposalId, member) -> {
            String name = names.get(member);
            if (name != null) {
                byProposal.put(proposalId, name);
            }
        });
        return byProposal;
    }

    @Override
    @GetMapping("/{requestId}/view/items")
    public CursorPage<AiConversationViewMatchResponse> viewItems(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID requestId,
            @RequestParam(required = false) String cursor) {
        CursorPage<CalendarEntry> page = listViewMatches.list(AuthenticatedUserId.of(accessToken), requestId, cursor);
        return new CursorPage<>(
                page.content().stream()
                        .map(AiConversationViewMatchResponse::from)
                        .toList(),
                page.nextCursor(),
                page.hasNext());
    }

    /**
     * 대화의 한 턴 — 보낸 말과 그 답. <b>답의 문장은 싣지 않는다.</b> "3개를 찾았어요"·"두 말을 함께 보고"·"일정을 찾지 못했어요"는 앱이
     * 이 값들({@code status}·{@code failureReason}·말 수·제안 수·{@code truncated}·{@code view})로 만든다.
     *
     * @param requestId 요청(잡) id. 기록 상세({@code GET /v1/interpretation-jobs/{id}/detail})와 같은 id다
     * @param status {@code WAITING}이면 앞의 요청을 읽는 동안 모인 말이고, {@code HELD}면 한도를 다 써 붙잡힌 요청이다
     * @param failureReason 제안 없이 끝난 이유({@code NO_SCHEDULE}·{@code FAILED}). 그 밖에는 없다
     * @param resetsAt 한도가 다시 차는 때. {@code HELD}일 때만 있고 보관함 목록의 값과 같다
     * @param messages 보낸 말. 보낸 차례다
     * @param analysis "AI 분석" 버튼으로 보낸 턴의 대상 일정. 그 밖의 턴에는 없다
     * @param truncated 답이 찾은 것이 내민 제안보다 많았다(요청 하나가 낼 수 있는 제안 수의 상한을 넘었다)
     * @param proposals 이 요청이 낳은 제안 전부. 상태를 가리지 않는다 — 수락·거절한 것도 대화에 남은 답이다
     * @param view 달력에 물은 말의 답. 묻지 않은 턴에는 없다
     * @param dismissed 이 턴이 "그거 넣지 마"로 닫은 앞 턴의 대기 카드. 닫은 카드는 제 턴의 {@code proposals}에 {@code REJECTED}로
     *     그대로 남는다. 없으면 빈 배열이다
     * @param answer 에이전트가 한 말 답. 에이전트가 답한 턴에만 있고, 앱이 제안 카드 위에 말풍선으로 그린다. 없으면 지금처럼 앱이
     *     값으로 문장을 만든다
     * @param actions AI가 이 턴에 남긴 확인 카드(모임 만들기 등). 상태를 가리지 않는다. 없으면 빈 배열이다
     * @param closedActions 이 턴이 같은 대상의 새 카드를 내며 닫은 앞 턴의 확인 카드 — 앱이 "앞 카드를 닫았어요"를 그린다. 닫힌 카드는 제
     *     턴의 {@code actions}에 {@code DECLINED}·{@code closedReason SUPERSEDED}로 남는다. 없으면 빈 배열이다
     * @param canContinue [남은 일정 찾기]를 그릴지 — 사진이 붙은 이 요청에서 다 만들지 못한 일정이 있고, 정상으로 끝났고, 아직 아무 요청도 이
     *     턴을 이어 찾지 않았다. 지난 턴이어도 참일 수 있다. 누르면 {@code POST /v1/schedule-interpretations}에 {@code continueFrom}만 싣는다
     * @param continuesRequestId 이 턴이 [남은 일정 찾기]로 이어 찾은 앞 요청. 이어 찾은 턴이 아니면 없다 — 앱은 보낸 말풍선을 "사진 N장 · 남은 일정
     *     찾기"로 그리고, 제안 없이 끝났으면 "사진에서 더 찾지 못했어요."를 쓴다
     */
    public record AiConversationTurnResponse(
            UUID requestId,
            InterpretationJobStatus status,
            InterpretationFailureReason failureReason,
            Instant resetsAt,
            List<InterpretationMessageResponse> messages,
            AiConversationAnalysisResponse analysis,
            boolean truncated,
            List<ScheduleProposalResponse> proposals,
            AiConversationViewResponse view,
            List<AiConversationDismissedResponse> dismissed,
            String answer,
            List<AiActionResponse> actions,
            AiConversationSourceResponse source,
            List<ResolvedByResponse> resolvedBy,
            List<AiConversationClosedActionResponse> closedActions,
            boolean canContinue,
            UUID continuesRequestId) {

        /**
         * 모임 방 턴 — 방의 글은 싣지 않는다(남이 쓴 글이다). 출처 줄(모임·방)과 모임 제안만이고, 처리는 모임 제안의 길
         * ({@code /v1/teams/{teamId}/proposals/{id}/accept·dismiss})이다. 누가 처리했으면 그 이름을 싣는다.
         */
        static AiConversationTurnResponse room(AiConversationTurn turn, TeamCard team, Map<UUID, String> resolvers) {
            InterpretationJob request = turn.request();
            TeamTagResponse tag = team == null ? null : new TeamTagResponse(team.teamId(), team.name(), team.color());
            ScheduleProposal first =
                    turn.proposals().isEmpty() ? null : turn.proposals().getFirst();
            return new AiConversationTurnResponse(
                    request.id(),
                    request.status(),
                    request.failureReason(),
                    null,
                    List.of(),
                    null,
                    turn.truncated(),
                    turn.proposals().stream()
                            .map(proposal -> ScheduleProposalResponse.from(
                                    proposal.withoutOriginalMessage(), List.of(), Targets.NONE, null, null, null, tag))
                            .toList(),
                    null,
                    List.of(),
                    null,
                    List.of(),
                    new AiConversationSourceResponse(
                            "ROOM",
                            team == null ? request.roomOrigin().teamId() : team.teamId(),
                            team == null ? null : team.name(),
                            first == null ? null : first.team().providerKey(),
                            first == null ? null : first.team().roomName()),
                    turn.proposals().stream()
                            .filter(proposal -> resolvers.containsKey(proposal.id()))
                            .map(proposal -> new ResolvedByResponse(proposal.id(), resolvers.get(proposal.id())))
                            .toList(),
                    List.of(),
                    false,
                    null);
        }

        static AiConversationTurnResponse from(
                AiConversationTurn turn,
                List<ScheduleProposalResponse> proposals,
                Map<UUID, Schedule> analyzed,
                String answer,
                List<AiActionResponse> actions,
                List<AiConversationClosedActionResponse> closedActions) {
            InterpretationJob request = turn.request();
            // 일정 없이 시작한 분석 턴도 있다(대상 칸이 비어 있다). Map.of는 null 키를 물으면 던진다.
            AiConversationAnalysisResponse analysis =
                    request.purpose() == InterpretationPurpose.ANALYZE && request.targetScheduleId() != null
                            ? AiConversationAnalysisResponse.of(
                                    request.targetScheduleId(), analyzed.get(request.targetScheduleId()))
                            : null;
            return new AiConversationTurnResponse(
                    request.id(),
                    request.status(),
                    request.failureReason(),
                    turn.resetsAt(),
                    InterpretationMessageResponse.from(request.messages()),
                    analysis,
                    turn.truncated(),
                    proposals,
                    turn.view() == null ? null : AiConversationViewResponse.from(turn.view()),
                    turn.dismissed().stream()
                            .map(card -> new AiConversationDismissedResponse(card.proposalId(), card.title()))
                            .toList(),
                    answer,
                    actions,
                    AiConversationSourceResponse.of(request),
                    List.of(),
                    closedActions,
                    turn.canContinue(),
                    request.continuesRequestId());
        }
    }

    /**
     * 이 턴이 닫은 앞 턴의 확인 카드 하나 — 같은 대상의 새 카드에 밀렸다.
     *
     * @param actionId 닫은 카드. 앞 턴의 {@code actions}에 같은 id가 있다(앞 턴이 이 페이지 밖일 수 있다)
     * @param summary 닫은 카드의 한 줄
     */
    public record AiConversationClosedActionResponse(UUID actionId, String kind, String summary) {
        static AiConversationClosedActionResponse from(PendingAction action) {
            return new AiConversationClosedActionResponse(action.id(), action.kind(), action.summary());
        }
    }

    /** 모임 제안을 처리한 멤버. */
    public record ResolvedByResponse(UUID proposalId, String name) {}

    /**
     * 턴이 어디서 왔는지 — 앱의 대화 화면(또는 ✦ 분석)·공유하기·모임 방. 앱은 공유를 "📎 공유한 글"로 줄여 그린다(2026-10-28 Q3).
     *
     * @param kind {@code APP}·{@code SHARE}·{@code ROOM}
     * @param teamId·teamName·providerKey·roomName 방 턴에만 있다
     */
    public record AiConversationSourceResponse(
            String kind, UUID teamId, String teamName, String providerKey, String roomName) {

        static AiConversationSourceResponse of(InterpretationJob request) {
            return new AiConversationSourceResponse(
                    request.source().isShare() ? "SHARE" : "APP", null, null, null, null);
        }
    }

    /**
     * 이 턴이 닫은 대기 카드 하나 — 앱이 "‘치과’를 넣지 않았어요"를 그린다(문구는 앱이 만든다).
     *
     * @param proposalId 닫은 제안. 앞 턴의 {@code proposals}에 같은 id가 {@code REJECTED}로 있다(앞 턴이 이 페이지 밖일 수 있다)
     * @param title 닫은 초안의 제목. 초안에 제목이 없었으면 비어 있다
     */
    public record AiConversationDismissedResponse(UUID proposalId, String title) {}

    /**
     * 분석한 일정. 제목·시각은 <b>지금의</b> 것이고 부른 사람이 보는 모습이다(함께 편집하는 사람도 같은 제목을 본다). 일정이 지워졌거나
     * 이제 볼 수 없으면 제목·시각이 비어 있다 — 앱은 그때 일정으로 건너가는 길을 그리지 않는다.
     *
     * @param startAt 일정의 시작(반복이면 계열의 첫 회차). 분석이 준비할 일의 마감을 이 날에서 셌다 — 앱이 "7일 전"으로 보여 준다
     * @param allDay 하루 종일 일정인가
     */
    public record AiConversationAnalysisResponse(
            UUID scheduleId, String title, OffsetDateTime startAt, Boolean allDay) {

        static AiConversationAnalysisResponse of(UUID scheduleId, Schedule seen) {
            return seen == null
                    ? new AiConversationAnalysisResponse(scheduleId, null, null, null)
                    : new AiConversationAnalysisResponse(scheduleId, seen.title(), seen.startAt(), seen.allDay());
        }
    }

    /**
     * 달력에 물은 말의 답 — 서버가 찾은 조건과 맞은 수, 앞의 줄들. 문장은 앱이 쓴다.
     *
     * @param from 서버가 실제로 찾은 기간의 시작(사용자 시간대의 날짜, 포함)
     * @param to 그 끝(포함하지 않는다). 하루면 다음 날이다
     * @param kinds 거른 성격. 비어 있으면 전부다
     * @param query 제목에 든 말. 없으면 비어 있다
     * @param status 남은 것({@code OPEN})·끝낸 것({@code DONE})으로 걸렀으면 그 값
     * @param next "다음 ~ 언제야" — 지금부터 처음 맞는 회차 하나
     * @param total 맞은 회차 전부의 수. 줄보다 많으면 앱이 "N개 더 보기"로 같은 기간의 달력 목록을 연다
     * @param items 앞의 줄들의 지금 모습. 지워졌거나 이제 볼 수 없는 줄은 빠지고 남은 줄의 번호는 그대로다
     */
    public record AiConversationViewResponse(
            LocalDate from,
            LocalDate to,
            List<ViewKind> kinds,
            String query,
            ViewStatus status,
            boolean next,
            int total,
            List<AiConversationViewItemResponse> items) {

        static AiConversationViewResponse from(CalendarViewReply reply) {
            ViewConditions conditions = reply.conditions();
            return new AiConversationViewResponse(
                    conditions.from(),
                    conditions.to(),
                    conditions.kinds(),
                    conditions.query(),
                    conditions.status(),
                    conditions.next(),
                    reply.total(),
                    reply.items().stream()
                            .map(AiConversationViewItemResponse::from)
                            .toList());
        }
    }

    /**
     * 답의 한 줄 — 회차 하나의 <b>지금</b> 모습, 부른 사람이 보는 대로.
     *
     * @param number 답을 낸 때의 차례(1부터). 앞의 줄이 빠져도 바뀌지 않는다
     * @param endAt 끝. 끝이 없는 일정이면 비어 있다
     * @param categoryKind 부른 사람이 보는 종류의 성격(함께하는 일정은 소유자 종류). 종류가 없으면 비어 있다
     * @param recurring 반복 일정인가
     * @param occurrenceDate 회차가 여럿인 일정(반복·며칠째 기념일)이면 이 회차의 원래 날짜. 그 밖에는 비어 있다
     * @param done 체크가 붙는 성격(할 일·챌린지)에서만 해냈는지. 그 밖에는 비어 있다
     */
    public record AiConversationViewItemResponse(
            int number,
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            ViewKind categoryKind,
            boolean recurring,
            LocalDate occurrenceDate,
            Boolean done) {

        static AiConversationViewItemResponse from(NumberedEntry numbered) {
            CalendarEntry entry = numbered.entry();
            return new AiConversationViewItemResponse(
                    numbered.number(),
                    entry.scheduleId(),
                    entry.title(),
                    entry.startAt(),
                    entry.endAt(),
                    entry.allDay(),
                    entry.kind(),
                    entry.recurring(),
                    entry.occurrenceDate(),
                    entry.checkable() ? entry.completed() : null);
        }
    }

    /** 보기 답의 "더 보기" 한 줄. 대화의 {@link AiConversationViewItemResponse}에서 번호만 빠진 모양이다. */
    public record AiConversationViewMatchResponse(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            ViewKind categoryKind,
            boolean recurring,
            LocalDate occurrenceDate,
            Boolean done) {

        static AiConversationViewMatchResponse from(CalendarEntry entry) {
            return new AiConversationViewMatchResponse(
                    entry.scheduleId(),
                    entry.title(),
                    entry.startAt(),
                    entry.endAt(),
                    entry.allDay(),
                    entry.kind(),
                    entry.recurring(),
                    entry.occurrenceDate(),
                    entry.checkable() ? entry.completed() : null);
        }
    }
}
