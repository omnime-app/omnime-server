package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * 보낸 글 안에서 사용자가 <b>골라 집은 것</b> 하나 — AI 대화 입력창에서 {@code @}로 고른 모임이나 {@code #}로 고른 일정.
 *
 * <p>글은 친 그대로 남고({@code "@러닝 크루 토요일 7시"}), 이 표식이 그 글의 어느 자리가 무엇을 가리키는지 따로 든다. 대화를 다시
 * 그릴 때 그 자리에 이름표를 다시 세우고, 해석은 이름을 짐작하지 않고 id로 안다.
 *
 * <p>자리는 글의 UTF-16 단위다. 앱(iOS의 {@code NSRange})과 서버({@code String})가 같은 단위로 센다.
 *
 * <p><b>가리키는 것이 아직 있는지·내가 볼 수 있는지는 여기서 보지 않는다.</b> 보낸 뒤 모임을 나가거나 일정이 지워질 수 있으므로
 * 그것은 읽을 때 정한다. 여기는 표식의 모양만 지킨다.
 *
 * @param id 고른 모임 또는 일정의 id
 * @param occurrenceDate 반복 일정의 한 회차를 고른 경우 그 회차의 날짜. 모임에는 없다
 * @param start 글 안에서 이름표가 시작하는 자리(UTF-16)
 * @param length 이름표의 길이(UTF-16)
 */
public record MessageMention(Kind kind, UUID id, LocalDate occurrenceDate, int start, int length) {

    /**
     * 한 말에 고를 수 있는 종류마다의 수. 모임은 무료로 들 수 있는 모임 수(5)와 같고, 일정은 같은 수로 둔다 — 고른 일정마다 AI가
     * 읽는 글이 한 줄씩 늘어난다.
     */
    public static final int MAX_PER_KIND = 5;

    /** 고른 것의 종류. */
    public enum Kind {
        TEAM,
        SCHEDULE
    }

    public MessageMention {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        if (start < 0 || length <= 0) {
            throw new InvalidMessageMentionException("A mention must cover a non-empty part of the text");
        }
        if (kind == Kind.TEAM && occurrenceDate != null) {
            throw new InvalidMessageMentionException("Only a schedule mention may name an occurrence");
        }
    }

    public static MessageMention team(UUID teamId, int start, int length) {
        return new MessageMention(Kind.TEAM, teamId, null, start, length);
    }

    public static MessageMention schedule(UUID scheduleId, LocalDate occurrenceDate, int start, int length) {
        return new MessageMention(Kind.SCHEDULE, scheduleId, occurrenceDate, start, length);
    }

    /** 무엇을 골랐는지 — 자리를 뺀 것. 같은 반복 일정의 다른 회차는 다른 것이다. */
    Picked picked() {
        return new Picked(kind, id, occurrenceDate);
    }

    record Picked(Kind kind, UUID id, LocalDate occurrenceDate) {}

    /** 이름표가 끝나는 자리 바로 뒤. */
    public int end() {
        return start + length;
    }
}
