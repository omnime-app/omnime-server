package com.jaeychoi.omnime.domain.interpretation.conversation;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryCursor;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewReply;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * AI 대화. 새 턴부터 한 페이지 10턴이고, 위로 올리면 앞 페이지를 읽는다.
 *
 * <p><b>대화는 최근 {@value #RECENT_DAYS}일이다</b> — 사용자 시간대로 {@value #RECENT_DAYS}일 전 0시부터(2026-10-28 기획 Q2). 그보다
 * 오래된 턴은 화면에서 사라진다(요청 기록 화면에는 남는다). 기준은 요청이 생긴 때({@code createdAt})다. 대화 화면에서 보낸 것·분석에
 * 공유하기를 더한 것이 턴이다({@link InterpretationJob#shownInConversation}).
 *
 * <p>커서는 기록과 같은 모양이다({@link InterpretationHistoryCursor}: 잡 id 하나를 감싼 것). 잡 id가 UUIDv7이라 id 순서가 곧
 * 만든 순서이고, 우리가 만든 형식이 아니면 400이다.
 *
 * <p><b>한 페이지의 조회 수는 턴 수와 무관하다.</b> 경계 한 번, 잡 한 번(말은 저장소가 묶어 한 번), 제안은 페이지 전체를 한 번
 * ({@link ListRequestProposals#byRequest}), 한도가 다시 차는 때는 붙잡힌 턴이 있을 때만 한 번이다. 달력에 물은 말의 답은 답 전부를
 * 한 번, 그 줄들의 지금 모습을 한 번에 읽는다({@link ListRequestViews#byRequest}). 턴이 닫은 대기 카드도 페이지 전체를 한 번에
 * 읽는다({@link ScheduleProposalRepository#findDismissedBy}).
 */
@RequiredArgsConstructor
public class ListAiConversation {

    /** 한 페이지의 턴 수. 앱이 고르지 않는다. */
    public static final int PAGE_SIZE = 10;

    private final InterpretationJobRepository jobs;
    private final ListRequestProposals requestProposals;
    private final InterpretationQuota quota;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    private final ListRequestViews requestViews;
    private final ScheduleProposalRepository proposals;

    /** 대화가 보이는 날 수. 이보다 오래된 턴은 대화에서 빠진다. */
    public static final int RECENT_DAYS = 30;

    public CursorPage<AiConversationTurn> recent(UUID userId, String cursor) {
        UUID afterId = cursor == null
                ? null
                : InterpretationHistoryCursor.decode(cursor).lastId();
        // 한 턴 더 불러 다음 페이지가 있는지 본다. 총 개수는 세지 않는다.
        List<InterpretationJob> found = jobs.findConversationPage(userId, startOf(userId), afterId, PAGE_SIZE + 1);
        boolean hasNext = found.size() > PAGE_SIZE;
        List<InterpretationJob> page = hasNext ? found.subList(0, PAGE_SIZE) : found;

        Map<UUID, List<ScheduleProposal>> proposed = requestProposals.byRequest(userId, page);
        List<UUID> requestIds = page.stream().map(InterpretationJob::id).toList();
        Map<UUID, CalendarViewReply> views = requestViews.byRequest(userId, requestIds);
        Map<UUID, List<DismissedProposal>> dismissed =
                requestIds.isEmpty() ? Map.of() : proposals.findDismissedBy(userId, requestIds);
        Instant resetsAt = page.stream().anyMatch(job -> job.status() == InterpretationJobStatus.HELD)
                ? quota.resetsAt(userId)
                : null;
        List<AiConversationTurn> turns = page.stream()
                .map(job -> new AiConversationTurn(
                        job,
                        proposed.get(job.id()),
                        job.status() == InterpretationJobStatus.HELD ? resetsAt : null,
                        views.get(job.id()),
                        dismissed.getOrDefault(job.id(), List.of())))
                .toList();
        String nextCursor =
                hasNext ? new InterpretationHistoryCursor(page.getLast().id()).encode() : null;
        return new CursorPage<>(turns, nextCursor, hasNext);
    }

    /** {@value #RECENT_DAYS}일 전 0시 — 사용자 시간대로 센다. */
    Instant startOf(UUID userId) {
        ZoneId zone = timezones.timezoneOf(userId);
        return LocalDate.ofInstant(clock.instant(), zone)
                .minusDays(RECENT_DAYS)
                .atStartOfDay(zone)
                .toInstant();
    }
}
