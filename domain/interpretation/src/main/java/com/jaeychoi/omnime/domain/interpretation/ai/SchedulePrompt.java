package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 모델에 보내는 지시문. <b>기준 시각을 함께 싣는 것이 이 타입의 존재 이유다.</b>
 *
 * <p>기준점이 없으면 모델은 상대 날짜를 풀지 못하고 지어낸다 — "다음 주 화요일"이 4월 16일로 돌아온
 * 일이 실제로 있었다. 기준 시각은 <b>사용자의 시간대</b>에서 만든다. 서버 시간대로 만들면 자정 근처의
 * "오늘"이 하루 어긋난다.
 *
 * <p>오프셋을 함께 못 박는 이유도 같다. 지시문이 "ISO-8601"까지만 말하면 모델이 {@code Z}로 내려주고,
 * 그러면 Asia/Seoul의 09:00이 사용자에게는 전날 일정으로 보인다.
 *
 * <p>지시문은 영어로 쓴다. 같은 내용을 한국어로 쓰면 토큰이 대략 두 배가 되고 얻는 것이 없다 —
 * 사용자 <b>입력</b>이 한국어인 것과는 별개 문제다.
 */
record SchedulePrompt(ZonedDateTime now) {

    /**
     * 저장된 제안이 어느 지시문에서 나왔는지 남기는 이름. 규칙은 {@code <이름>-<본문을 마지막으로 고친
     * 날짜>}다. 순번을 쓰지 않는 이유는 마이그레이션 파일명과 같다 — 여러 브랜치가 같은 번호를 집는다.
     * <b>아래 본문을 고치면 이 날짜도 함께 올린다.</b>
     */
    static final String VERSION = "schedule-extraction-2026-08-31";

    /** {@code 2026-08-31T06:45+09:00 Mon}. 요일까지 주면 "다음 주 화요일"을 세는 기준이 분명해진다. */
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX E", Locale.ENGLISH);

    /**
     * 필드 목록을 산문이 아니라 JSON 뼈대로 적는다. 같은 계약을 문장으로 풀어 쓰면 토큰만 늘고 모델이
     * 지키는 정도는 나아지지 않는다.
     */
    String text() {
        return """
                Extract one calendar event from the input.
                Now: %s. Zone: %s.
                Resolve relative dates against Now. Emit times with that offset.
                JSON only:
                {"title":str,"startAt":iso|null,"endAt":iso|null,"allDay":bool,
                "location":str|null,"description":str|null,
                "recurrence":"NONE|DAILY|WEEKLY|MONTHLY|YEARLY","recurrenceEndAt":iso|null,
                "confidence":0..1}
                Unknown -> null. Never guess a date."""
                .formatted(REFERENCE_INSTANT.format(now), now.getZone().getId());
    }
}
