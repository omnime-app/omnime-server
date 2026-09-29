package com.jaeychoi.omnime.domain.memo;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 메모장의 메모 한 장. "다음 주 목요일쯤 민지랑 저녁"처럼 아직 일정이 되지 못한 흐릿한 계획을 적어 두는 자리다.
 *
 * <p><b>{@code writtenAt}은 "쓴 시각"이다.</b> 처음 쓸 때 정해지고 <b>고칠 때마다 고친 시각으로 바뀐다</b> — 고친 메모는
 * 그때 새로 쓴 것으로 본다. 목록의 차례도 이 값을 따르므로 방금 고친 메모가 맨 위로 온다.
 *
 * <p>이 값이 따로 있는 까닭은 메모 안의 상대 날짜 때문이다. "다음 주 목요일"은 <b>쓴 날을 기준으로</b> 풀어야 뜻이 맞고,
 * 나중에 메모를 AI에 넘길 때 그 기준이 이 값이다. 고친 메모의 기준을 고친 날로 두는 것도 같은 이유다 — 고치면서 날짜 말을
 * 다시 적었다면 그 말은 고친 날에 한 말이다.
 *
 * <p>시각은 마이크로초로 자른다. Postgres가 그만큼만 들고 있어, 자르지 않으면 방금 쓴 메모의 응답과 다시 읽은 값이 어긋나고
 * 그 값으로 만든 커서가 경계에서 한 줄을 흘린다.
 */
public record Memo(UUID id, UUID userId, String text, Instant writtenAt) {

    /** 새로 쓴 메모. {@code text}는 이미 다듬어 검사를 마친 글이다({@link MemoText}). */
    public static Memo write(UUID userId, String text, Instant now) {
        return new Memo(UuidV7.generate(), userId, text, writtenAtOf(now));
    }

    /** 고친 메모. 쓴 시각도 함께 바뀐다. */
    public Memo edited(String newText, Instant now) {
        return new Memo(id, userId, newText, writtenAtOf(now));
    }

    /** 지금을 저장할 수 있는 "쓴 시각"으로 — 마이크로초로 자른다. */
    public static Instant writtenAtOf(Instant now) {
        return now.truncatedTo(ChronoUnit.MICROS);
    }
}
