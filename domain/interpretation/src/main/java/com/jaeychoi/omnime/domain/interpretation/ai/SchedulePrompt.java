package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.DayOfWeek;
import java.time.LocalDate;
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
 * <p><b>"calendar event"라고만 쓰면 마감이 빠진다.</b> "8월 31일까지 증빙내역서를 제출해주세요"를 보낸
 * 사용자에게 {@code NO_SCHEDULE}이 돌아간 일이 있었다. 모델이 제출 마감을 <i>행정 공지</i>로 읽고
 * 회의·약속만 일정으로 셌기 때문이다. 파이프라인은 멀쩡했고 모델이 빈 배열을 돌려준 것이라, 달력에
 * 오르는 것이 무엇인지를 첫 줄에서 열거한다. 마감에는 시각이 없는 경우가 많아 종일 일정으로 접는
 * 규칙을 함께 둔다 — 없으면 모델이 시각을 지어내거나 시작을 못 정해 그 건을 버린다.
 *
 * <p><b>반복·기간·별개 일정을 가르는 것도 여기서 한다.</b> 예전 지시문은 {@code startAt}이 반복
 * 일정에서 무엇을 뜻하는지 말하지 않은 채 바로 옆에 "날짜를 지어내지 말라"를 두었다. "오늘부터 오후
 * 4시 스터디 매주"에 모델이 {@code startAt}을 비워 돌려줬고, 제목·시작 시각이 없는 결과는 제안이 되지
 * 못해 {@code NO_SCHEDULE}로 끝났다. 비워 두는 것이 지시를 지키는 것처럼 보였던 셈이다. 배열을
 * 돌려주게 되면서 같은 모호함이 "회차마다 한 건"으로 번질 수 있어 명시적으로 금지한다.
 *
 * <p><b>조치를 함께 묻는 이유는 그것이 언어 판단이기 때문이다.</b> "회의가 4시로 변경되었습니다"와
 * "내일 3시에 회의합시다"는 임베딩 공간에서 거의 같은 자리에 있어 벡터로는 갈리지 않는다 — 둘을 가르는
 * 것은 낱말 하나다. 그 문장을 이미 읽고 있는 모델에게 필드 하나를 더 묻는 것이 판정기를 하나 더
 * 세우는 것보다 싸고 정확하다.
 *
 * <p><b>변경은 시각이 둘이다.</b> "내일 일정 다음주 화요일로 옮겨"에는 기존 시각(내일)과 새 시각(다음
 * 주 화요일)이 함께 들어 있는데, 칸이 하나뿐이면 둘 중 하나가 버려진다. 실제로 버려진 것은 기존
 * 시각이었고, 그러면 대상 찾기가 <b>일정이 없는 자리를 뒤진다</b> — 새 시각 근처에 그 일정이 있을 리
 * 없다. {@code targetStartAt}이 그 자리를 채운다.
 *
 * <p><b>날짜만 주는 변경을 받는 칸이 {@code newDate}다.</b> "오늘 있는 일정 10일 뒤로 미뤄줘",
 * "내일있는 일정 전부 10일 뒤로 옮겨", "내일 있는 일정 전부 9/13일로 옮겨", "내일 일정 다음주 화요일로
 * 변경" — 네 건이 전부 {@code NOT_SCHEDULE_TALK}로 끝났다. 모델이 {@code {"events":[]}}를 돌려준
 * 것이고, 이유는 {@code startAt}이 필수였기 때문이다. "10일 뒤로"의 <b>날짜</b>는 {@code Now}로 풀
 * 수 있지만 <b>시각</b>은 기존 일정의 것이라 모델이 알 길이 없다 — 사용자 달력을 보지 못한다. 채울 수
 * 없으니 지시대로 그 건을 버렸다.
 *
 * <p>종일 일정으로 접는 규칙을 따르는 것은 더 나쁘다. 멀쩡한 오후 회의가 종일 00:00으로 뭉개진다.
 * 그래서 접는 규칙은 <b>생성에만</b> 적용하고, 변경은 날짜만 말해도 되게 열어 준다. 비어 있는
 * {@code startAt}은 "시각은 그대로 둔다"는 뜻이고, 그 시각을 아는 것은 대상 일정 자신이다.
 *
 * <p>이름 없이 시각으로만 가리키는 지시도 받아야 한다. "내일 일정"은 이름이 아니라서, 제목을 못 만든
 * 모델이 그 건을 통째로 버렸다({@code NO_SCHEDULE}로 끝난 실제 입력이다).
 *
 * <p>모르면 {@code CREATE}로 기울인다. 변경·취소로 잘못 읽으면 있던 일정이 건드려지지만, 생성으로
 * 잘못 읽으면 일정이 하나 더 생길 뿐이고 사용자가 지우면 된다.
 *
 * <p>지시문은 영어로 쓴다. 같은 내용을 한국어로 쓰면 토큰이 대략 두 배가 되고 얻는 것이 없다 —
 * 사용자 <b>입력</b>이 한국어인 것과는 별개 문제다.
 */
record SchedulePrompt(ZonedDateTime now, int maxEvents, String hint) {

    /**
     * 저장된 제안이 어느 지시문에서 나왔는지 남기는 이름. 규칙은 {@code <이름>-<본문을 마지막으로 고친
     * 날짜>}다. 순번을 쓰지 않는 이유는 마이그레이션 파일명과 같다 — 여러 브랜치가 같은 번호를 집는다.
     * <b>아래 본문을 고치면 이 날짜도 함께 올린다.</b>
     *
     * <p>이름 쪽도 함께 옮긴다. 같은 날에 두 번 고치면 날짜만으로는 갈리지 않고, 저장된 제안이 어느
     * 본문에서 나왔는지가 갈리지 않으면 이 값이 있을 이유가 없다.
     */
    static final String VERSION = "schedule-target-examples-2026-09-02";

    /** {@code 2026-08-31T06:45+09:00 Mon}. 요일까지 주면 "다음 주 화요일"을 세는 기준이 분명해진다. */
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX E", Locale.ENGLISH);

    /**
     * 필드 목록을 산문이 아니라 JSON 뼈대로 적는다. 같은 계약을 문장으로 풀어 쓰면 토큰만 늘고 모델이
     * 지키는 정도는 나아지지 않는다.
     *
     * <p><b>모르는 필드는 null이 아니라 빼게 한다.</b> {@code max_tokens}는 512 그대로인데 한 건이
     * 아니라 여러 건이 오게 됐다. 한 건은 null을 빼면 70~85 출력 토큰이라 다섯 건이 여유 있게 들어간다 —
     * 그 여유가 나오는 자리가 바로 여기다. {@code "description":null}을 다섯 번 적으면 그만큼 사라진다.
     */
    /**
     * 힌트는 입력이 아니라 <b>지시</b>다. 본문에 섞어 넣으면 모델에게는 입력이 조금 길어진 것일 뿐이라
     * 그대로 무시된다 — 표식만 달아 봤지만 같은 오독이 되풀이됐다. 지시문 쪽에 자기 칸을 주고
     * 우선순위를 못 박아야 따른다.
     */
    private String hintSection() {
        if (hint == null || hint.isBlank()) {
            return "";
        }
        return """

                HINT from the user, correcting how you read this input last time:
                "%s"
                The HINT outranks your own reading. Where they disagree, follow the HINT."""
                .formatted(hint.strip().replace("\"", "'"));
    }

    String text() {
        return """
                Extract calendar events: meetings, appointments, deadlines, due dates, submissions.
                JSON only:
                {"events":[{"action":"CREATE|UPDATE|CANCEL","targetStartAt":iso,"title":str,
                "startAt":iso,"newDate":"YYYY-MM-DD","endAt":iso,"allDay":bool,
                "location":str,"description":str,
                "recurrence":"NONE|DAILY|WEEKLY|MONTHLY|YEARLY","recurrenceEndAt":iso,
                "confidence":0..1}],"truncated":bool}
                Omit unknown fields; never emit null. title and confidence are always required.
                CREATE also needs startAt. UPDATE needs startAt or newDate or one changed field.
                CANCEL needs a title that points at the event, plus targetStartAt when the input says
                when that event is.

                CREATE: a new event. UPDATE: an existing one changes. CANCEL: an existing one will
                not happen. When unsure, CREATE.

                For UPDATE and CANCEL, separate the existing TARGET from the requested CHANGE.
                targetStartAt is the TARGET's current time, never where it is moving to. Resolve it
                from any date, weekday or relative word that identifies the existing event, including
                wording that ends up in title - which names the existing event, not the new one.
                If only its date is known, use 00:00.
                If you cannot work out the target time at all, leave targetStartAt out and still emit
                the entry.

                The CHANGE goes elsewhere. For UPDATE, a new date with no clock time -> newDate, and
                the event keeps the time it already has, which you cannot see. A new clock time ->
                startAt. Never emit both. For CANCEL, startAt is the event's own time.

                Rate confidence per event, not for the input as a whole.
                Repeating ("every Tuesday") -> ONE event: set recurrence, and startAt is the FIRST
                occurrence. Never expand a repeat into one entry per occurrence.
                recurrence has no weekday list: "every Mon and Wed" is TWO WEEKLY events.
                Spanning ("Sep 5-6 workshop") -> ONE event whose startAt and endAt cross days.
                An event never both repeats and spans days; pick the one the input means.
                Separate entries are for genuinely different events.
                At most %d events; set "truncated":true if the input has more.
                For CREATE only, a date with no clock time -> allDay true and startAt at 00:00 that
                day. Never fold an UPDATE that way; use newDate.
                Never guess a date you cannot resolve at all.
                No event at all -> {"events":[]}.

                Now: %s. Zone: %s.
                %s
                Resolve relative dates against the table above. Emit times with that offset.

                Examples, copy this shape exactly:
                "오늘 일정 일주일 뒤로 미뤄줘"
                {"events":[{"action":"UPDATE","targetStartAt":"%sT00:00%s","title":"오늘 일정","newDate":"%s","confidence":0.9}],"truncated":false}
                "내일 회의 3시로 옮겨줘"
                {"events":[{"action":"UPDATE","targetStartAt":"%sT00:00%s","title":"회의","startAt":"%sT15:00%s","confidence":0.9}],"truncated":false}%s"""
                .formatted(
                        maxEvents,
                        REFERENCE_INSTANT.format(now),
                        now.getZone().getId(),
                        dateTable(),
                        now.toLocalDate(),
                        offset(),
                        now.toLocalDate().plusWeeks(1),
                        now.toLocalDate().plusDays(1),
                        offset(),
                        now.toLocalDate().plusDays(1),
                        offset(),
                        hintSection());
    }

    /**
     * 상대 날짜를 미리 풀어 표로 준다.
     *
     * <p>모델은 날짜 계산을 <b>할 줄 안다</b> — "오늘 일정 일주일 뒤로"에서 오늘+7을 정확히 맞췄다.
     * 문제는 그 값을 <b>중간 계산으로만 쓰고 버린다</b>는 것이었다. 표로 주면 계산이 아니라 베껴 쓰기가
     * 되어 {@code targetStartAt}에 남길 값이 눈앞에 있게 된다.
     *
     * <p>기준 시각은 서버가 이미 알고 있다. 모델에게 시킬 이유가 없는 일이다.
     */
    private String dateTable() {
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return """
                today=%s tomorrow=%s +2days=%s +3days=%s yesterday=%s
                this week Mon..Sun=%s..%s  next week Mon..Sun=%s..%s"""
                .formatted(
                        today,
                        today.plusDays(1),
                        today.plusDays(2),
                        today.plusDays(3),
                        today.minusDays(1),
                        monday,
                        monday.plusDays(6),
                        monday.plusWeeks(1),
                        monday.plusWeeks(1).plusDays(6));
    }

    /** 예시에 실을 오프셋. 지시문이 "이 오프셋으로 내라"고 말하므로 예시도 같은 값이어야 한다. */
    private String offset() {
        return now.getOffset().getId().equals("Z") ? "+00:00" : now.getOffset().getId();
    }
}
