package com.jaeychoi.omnime.domain.assistant.tool;

import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 사진 이어 찾기(2026-11-02, 기획 omni-photo-continue)의 이번 턴 몫 — <b>어디서부터 찾는지</b>(들어오는 기준)와 <b>어디까지 만들었고 더
 * 있는지</b>(나가는 기준)를 함께 든다. 한 턴에 하나이고 맡긴 에이전트와 함께 쓴다({@link TurnTaint}와 같다).
 *
 * <p><b>기준은 코드가 정한다.</b> 묶음 제안 도구({@code propose_creates})는 날짜·시각 순(종일은 그날 0시)으로 줄 세워 만들므로, 만든 카드의
 * 가장 늦은 시작이 "여기까지 만들었다"이다. 도구가 남은 것을 돌려주었거나(more) 관문이 상한에 닿아 그 도구를 막았으면 "더 있음"이고, 그때만
 * {@link #cursor}가 있다. 이어 찾는 턴은 그 값을 {@link #after}로 받아 도구가 그보다 이른 항목을 버린다 — 모델이 무엇을 내든 같다.
 */
public final class TurnContinuation {
    private final Optional<Instant> after;
    /** 앞 턴이 기준 시각에 만든 카드의 이름(띄어쓰기·대소문자를 뺀 것). 같은 시각의 다른 일정은 남기고 같은 일정만 버린다. */
    private final Set<String> madeAtCursor;

    private Instant lastMade;
    private boolean more;

    /** 이어 찾는 턴이 아니다. */
    public TurnContinuation() {
        this(Optional.empty());
    }

    /** @param after 이 턴이 찾을 첫 시각. 이보다 이른 것은 앞 턴이 이미 만들었다 */
    public TurnContinuation(Optional<Instant> after) {
        this(after, Set.of());
    }

    /**
     * @param after 이 턴이 찾을 첫 시각. 이보다 이른 것은 앞 턴이 이미 만들었다
     * @param madeAtCursor 앞 턴이 바로 그 시각에 만든 카드의 이름 — 기준과 같은 시각의 항목은 남기되 이 이름이면 버린다. 확인을 기다리는 카드는
     *     달력에 없어 "같은 날 같은 일정" 검사가 보지 못한다
     */
    public TurnContinuation(Optional<Instant> after, Collection<String> madeAtCursor) {
        this.after = Objects.requireNonNull(after, "after");
        this.madeAtCursor = madeAtCursor.stream().map(TurnContinuation::plain).collect(Collectors.toUnmodifiableSet());
    }

    /** 이 턴이 찾을 첫 시각. 이어 찾는 턴이 아니면 비어 있다. */
    public Optional<Instant> after() {
        return after;
    }

    /**
     * 앞 턴이 이미 만든 데인가 — 기준보다 이르거나, 기준과 같은 시각에 같은 이름(띄어쓰기·대소문자 무시)으로 이미 만들었다. 이어 찾는 턴이 아니면
     * 언제나 거짓이다.
     *
     * @param start 항목의 정렬 기준(종일은 그날 0시)
     */
    public boolean alreadyMade(Instant start, String title) {
        if (after.isEmpty()) {
            return false;
        }
        Instant cursor = after.get();
        return start.isBefore(cursor) || (start.equals(cursor) && madeAtCursor.contains(plain(title)));
    }

    private static String plain(String title) {
        return title == null ? "" : title.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /** 묶음 제안 도구가 카드 하나를 만들었다 — 그 항목의 정렬 기준(종일은 그날 0시). */
    public synchronized void made(Instant start) {
        if (lastMade == null || start.isAfter(lastMade)) {
            lastMade = start;
        }
    }

    /** 만들지 못하고 남은 항목이 있다. */
    public synchronized void more() {
        more = true;
    }

    /** 다음에 이어 찾을 기준 — 남은 것이 있고 묶음 제안 도구가 카드를 하나라도 만들었을 때만. */
    public synchronized Optional<Instant> cursor() {
        return more ? Optional.ofNullable(lastMade) : Optional.empty();
    }
}
