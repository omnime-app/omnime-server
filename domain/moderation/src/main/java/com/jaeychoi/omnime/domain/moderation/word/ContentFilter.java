package com.jaeychoi.omnime.domain.moderation.word;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 다른 사람에게 보이는 글(모임 이름·설명, 닉네임, 모임 일정·일정 조율·공유 일정 제목)을 저장하기 전에 금칙어를 본다(Apple 가이드라인 1.2의
 * "걸러 내기"). 걸리면 저장하지 않고 {@link ContentNotAllowedException}이다.
 *
 * <p><b>낱말은 표({@code banned_words})에 있고 여기서 잠깐 들고 있는다.</b> 저장마다 표를 읽지 않으려고 {@code refresh}마다 한 번
 * 다시 읽는다. 운영 콘솔이 낱말을 넣고 빼면 같은 서버에서는 곧바로 버린다({@link #invalidate}) — 다른 서버는 다음 새로 읽기에서
 * 따라온다.
 *
 * <p>견주기는 {@link NormalizedText} 둘의 부분 일치다. 사이에 띄어쓰기·문장부호를 넣어 피하는 것("시 발")은 막고, 띄어 쓴 두 말의
 * 끝과 처음이 우연히 이어지는 것("5시 발표")은 걸지 않는다. 한 낱말 안에 숨은 것은 걸린다 — 그래서 기본 표에는 다른 말에 잘 섞이지 않는
 * 낱말만 둔다.
 */
public class ContentFilter {

    private final BannedWords words;
    private final Duration refresh;
    private final Clock clock;

    private volatile Snapshot snapshot;

    public ContentFilter(BannedWords words, Duration refresh, Clock clock) {
        this.words = words;
        this.refresh = refresh;
        this.clock = clock;
    }

    /**
     * @param field 요청 본문의 칸 이름 — 걸리면 그대로 응답에 실린다
     * @param text 비어 있으면 볼 것이 없다
     * @throws ContentNotAllowedException 금칙어가 들어 있다(422)
     */
    public void requireAllowed(String field, String text) {
        if (!allows(text)) {
            throw new ContentNotAllowedException(field);
        }
    }

    public boolean allows(String text) {
        if (text == null || text.isBlank()) {
            return true;
        }
        NormalizedText normalized = NormalizedText.of(text);
        return current().words().stream().noneMatch(normalized::contains);
    }

    /** 들고 있던 낱말을 버린다. 다음 검사가 표를 다시 읽는다. */
    public void invalidate() {
        snapshot = null;
    }

    private Snapshot current() {
        Instant now = clock.instant();
        Snapshot held = snapshot;
        if (held == null || !now.isBefore(held.loadedAt().plus(refresh))) {
            held = new Snapshot(
                    words.activeWords().stream().map(NormalizedText::new).toList(), now);
            snapshot = held;
        }
        return held;
    }

    private record Snapshot(List<NormalizedText> words, Instant loadedAt) {}
}
