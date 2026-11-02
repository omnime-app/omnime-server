package com.jaeychoi.omnime.domain.admin.inbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 처리함 — 문의와 신고를 한곳에서(VIEWER 이상). 운영 건 상태로 거르고, 열린 건은 오래 기다린 차례로, 커서로 넘긴다.
 *
 * <p><b>감사 로그를 남기지 않는다</b> — 목록에 글이 없어서다({@link InboxItem}). 내용을 보려면 한 건을 열어야 하고 그 조회가 남긴다. 둘은 한
 * 쌍이다(문의 목록 {@code ListAdminInquiries}와 같은 까닭).
 *
 * <p>문의는 답 한 번으로 닫힌다(기획 2026-11-01 Q3). 잘못 나간 자동 답을 고쳐 보낼 길은 없고, 의심되는 것에 표시만 한다
 * ({@link InboxItem#autoReplyNeedsReview()}).
 */
@RequiredArgsConstructor
public class ListInbox {

    /** 한 장의 상한. 화면이 더 큰 값을 보내도 여기서 잘린다. */
    public static final int MAX_PAGE_SIZE = 50;

    static final int DEFAULT_PAGE_SIZE = 30;

    /** 운영 채널에 올리는 데 걸리는 넉넉한 시간. 집은 지 이만큼 지나도 메시지 자리가 없으면 못 올린 것이다. */
    static final Duration POSTING_GRACE = Duration.ofMinutes(1);

    /** 자동 답 뒤 같은 회원이 이 안에 또 문의하면, 그 답이 도움이 안 됐을 수 있다. */
    static final Duration AUTO_REPLY_FOLLOW_UP = Duration.ofHours(24);

    private static final Set<String> KINDS = Set.of("INQUIRY", "REPORT");

    private final InboxRepository inbox;
    private final Clock clock;

    /**
     * @param view 비면 열린 칸. {@code state}가 있으면 무시하고 그 상태가 든 칸이다
     * @param state 상태 하나만 볼 때
     * @param kind {@code INQUIRY}·{@code REPORT}. 비면 둘 다
     */
    public CursorPage<InboxItem> list(InboxView view, String state, String kind, String cursor, Integer size) {
        List<String> states;
        InboxView shown;
        if (state == null || state.isBlank()) {
            shown = view == null ? InboxView.OPEN : view;
            states = shown.states();
        } else {
            shown = InboxView.of(state.strip());
            if (shown == null) {
                throw new PageRequest.InvalidPageRequestException("unknown support case state: " + state);
            }
            states = List.of(state.strip());
        }
        if (kind != null && !KINDS.contains(kind)) {
            throw new PageRequest.InvalidPageRequestException("unknown support case kind: " + kind);
        }

        Instant now = clock.instant();
        CursorPage<InboxItem> page = inbox.findPage(new InboxQuery(
                states, shown.oldestFirst(), kind, cursor, pageSize(size), now, POSTING_GRACE, AUTO_REPLY_FOLLOW_UP));
        return new CursorPage<>(
                page.content().stream().map(item -> item.waitedUntil(now)).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements());
    }

    /** 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다. */
    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + requested);
        }
        if (requested == null) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }
}
