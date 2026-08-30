package com.jaeychoi.omnime.domain.schedule.model;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;

/**
 * 일정 목록 커서 페이징의 불투명 커서. {@code (anchor, startAt, id)} 튜플을 인코딩한다.
 *
 * <p>{@code anchor}는 "아직 끝나지 않았는지"를 판정하는 기준 시각이다({@code COALESCE(endAt, startAt) >
 * anchor}). 첫 페이지의 기준 시각을 커서에 실어 다음 페이지에도 그대로 적용해야, 페이지를 넘기는 도중
 * 시간이 흘러도 이미 끝난 일정이 뒤늦게 끼어들지 않는다.
 *
 * <p>클라이언트가 커서를 직접 조립하지 못하게 Base64 URL-safe로 감싼다. 정렬 기준({@code startAt ASC,
 * id ASC})과 커서의 튜플이 어긋나면 페이지 경계에서 항목이 중복되거나 누락된다.
 */
public record ScheduleCursor(OffsetDateTime anchor, OffsetDateTime startAt, UUID id) {

    private static final String SEPARATOR = "|";

    public String encode() {
        String raw = anchor + SEPARATOR + startAt + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static ScheduleCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\" + SEPARATOR, -1);
            if (parts.length != 3) {
                throw new InvalidScheduleCursorException(cursor);
            }
            OffsetDateTime anchor = OffsetDateTime.parse(parts[0]);
            OffsetDateTime startAt = OffsetDateTime.parse(parts[1]);
            UUID id = UUID.fromString(parts[2]);
            return new ScheduleCursor(anchor, startAt, id);
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvalidScheduleCursorException(cursor, e);
        }
    }
}
