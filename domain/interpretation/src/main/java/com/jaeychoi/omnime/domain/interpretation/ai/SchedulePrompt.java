package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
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
 * 오르는 것이 무엇인지를 첫 줄에서 열거한다.
 *
 * <p><b>반복·기간·별개 일정을 가르는 것도 여기서 한다.</b> "오늘부터 오후 4시 스터디 매주"에 모델이
 * {@code startAt}을 비워 돌려줬고, 제목·시작 시각이 없는 결과는 제안이 되지 못해 {@code NO_SCHEDULE}로
 * 끝났다. 비워 두는 것이 지시를 지키는 것처럼 보였던 셈이다.
 *
 * <p><b>조치를 함께 묻는 이유는 그것이 언어 판단이기 때문이다.</b> "회의가 4시로 변경되었습니다"와
 * "내일 3시에 회의합시다"는 임베딩 공간에서 거의 같은 자리에 있어 벡터로는 갈리지 않는다 — 둘을 가르는
 * 것은 낱말 하나다. 그 문장을 이미 읽고 있는 모델에게 필드 하나를 더 묻는 것이 판정기를 하나 더
 * 세우는 것보다 싸고 정확하다.
 *
 * <p><b>변경에는 시각이 둘이라, 응답도 두 층으로 받는다.</b> "내일 일정 다음주 화요일로 옮겨"에는 기존
 * 시각(내일)과 새 시각(다음 주 화요일)이 함께 들어 있는데, 한 평면에 두면 둘 중 하나가 버려진다.
 * 실제로 버려진 것은 기존 시각이었고, 그러면 대상 찾기가 <b>일정이 없는 자리를 뒤진다</b>.
 * {@code reference}가 바뀌기 전을, {@code changes}가 바뀐 뒤를 든다 — 규칙 한 줄로 막던 것을 모양으로
 * 막는다.
 *
 * <p><b>바꿀 값을 넣는 칸이 넷인 이유는 사용자가 아는 것이 네 가지이기 때문이다.</b> "오늘 있는 일정
 * 10일 뒤로 미뤄줘", "내일 있는 일정 전부 9/13일로 옮겨" 같은 입력 넷이 전부 {@code NOT_SCHEDULE_TALK}로
 * 끝난 적이 있다. {@code startAt}이 필수였고, 그 <b>날짜</b>는 {@code Now}로 풀 수 있지만 <b>시각</b>은
 * 기존 일정의 것이라 모델이 알 길이 없어서다 — 사용자 달력을 보지 못한다. 채울 수 없으니 지시대로 그
 * 건을 버렸다. 지금은 아는 만큼만 말하면 된다.
 *
 * <p>이름 없이 가리키는 지시도 받아야 한다. "내일 일정 전부"는 이름이 아니라서, 제목을 못 만든 모델이
 * 그 건을 통째로 버렸다({@code NO_SCHEDULE}로 끝난 실제 입력이다). {@code scope}가 그 자리를 채운다.
 *
 * <p>모르면 {@code CREATE}로 기울인다. 변경·취소로 잘못 읽으면 있던 일정이 건드려지지만, 생성으로
 * 잘못 읽으면 일정이 하나 더 생길 뿐이고 사용자가 지우면 된다.
 *
 * <p>지시문은 영어로 쓴다. 같은 내용을 한국어로 쓰면 토큰이 대략 두 배가 되고 얻는 것이 없다 —
 * 사용자 <b>입력</b>이 한국어인 것과는 별개 문제다.
 *
 * <p><b>하위 작업도 조치 하나로 받는다({@code STEPS}).</b> "내일 발표 준비에 리허설 추가해 줘"는 일정이 아니라
 * 그 일정에 딸린 목록을 고치는 말이라, 대상은 변경처럼 {@code reference}로 가리키고 무엇을 할지는
 * {@code stepChanges}에 따로 받는다. 모델은 사용자의 목록을 볼 수 없으므로 줄은 사용자가 한 말로만 가리킨다 —
 * 실제 줄은 서버가 찾는다. 새 일정이 이미 조각을 말하면({@code TASK}) {@code schedule.steps}에 받는다.
 *
 * <p><b>3단계(2026-09-24)에 칸 다섯을 더했다.</b> 분 단위 이동({@code timeShiftMinutes}), 새 제목({@code newTitle}),
 * 종류 이름({@code category}), 이름·날짜 없이 가리키기({@code reference.recent}), 반복 회차 범위
 * ({@code reference.occurrenceScope}). 새 제목은 <b>찾는 말과 섞이지 않게</b> 규칙 한 줄로 가른다 — 섞이면 찾는 말이 제목을
 * 덮는다. "최근 일정"은 표시만 받고 어느 일정인지는 서버가 고른다: 다른 일정의 제목을 지시문에 싣지 않는다(개인정보, 그리고
 * 사람마다 다른 글은 캐싱을 깬다). 날짜가 없는 예시 둘은 고정부에 둔다.
 *
 * <p><b>변동값은 전부 뒤에 둔다</b>({@code Now}, 날짜 표, 예시 날짜, HINT). 앞에 있으면 접두어가 매번
 * 달라져 프롬프트 캐싱을 통째로 못 탄다 — 토큰 몇십 개 아끼는 것보다 이 효과가 크다.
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
    static final String VERSION = "schedule-changes-2026-09-24";

    /** {@code 2026-08-31T06:45+09:00 Mon}. 요일까지 주면 "다음 주 화요일"을 세는 기준이 분명해진다. */
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX E", Locale.ENGLISH);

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

    /**
     * 필드 목록을 산문이 아니라 JSON 뼈대로 적는다. 같은 계약을 문장으로 풀어 쓰면 토큰만 늘고 모델이
     * 지키는 정도는 나아지지 않는다.
     *
     * <p><b>모르는 필드는 null이 아니라 빼게 한다.</b> {@code max_tokens}는 512이고 한 건이 아니라 여러
     * 건이 오는데, null을 빼면 한 건이 40~70 출력 토큰이라 다섯 건이 여유 있게 들어간다 —
     * 그 여유가 나오는 자리가 바로 여기다. {@code "description":null}을 다섯 번 적으면 그만큼 사라진다.
     */
    String text() {
        LocalDate today = now.toLocalDate();
        LocalDate tomorrow = today.plusDays(1);
        LocalDate dayAfter = today.plusDays(2);
        LocalDate nextTuesday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(1)
                .plusDays(1);
        String offset = offset();
        return """
                Extract calendar events: meetings, appointments, deadlines, due dates, submissions.
                JSON only:
                {"events":[{"action":"CREATE|UPDATE|CANCEL|STEPS","confidence":0..1,
                "schedule":{"title":str,"startAt":iso,"endAt":iso,"allDay":bool,"location":str,
                "description":str,"kind":"PLAIN|TODO|TASK|CHALLENGE|ANNIVERSARY",
                "recurrence":"NONE|DAILY|WEEKLY|MONTHLY|YEARLY","recurrenceWeekdays":[1..7],
                "recurrenceEndAt":iso,"anniversarySinceYear":int,"steps":[str]},
                "reference":{"scope":"ONE|ALL","query":str,"from":iso,"to":iso,"location":str,"allDay":bool,
                "recent":true,"occurrenceScope":"THIS|ALL"},
                "changes":{"startAt":iso,"date":"YYYY-MM-DD","dateShiftDays":int,"timeOfDay":"HH:mm",
                "timeShiftMinutes":int,"endAt":iso,"location":str,"allDay":bool,"newTitle":str,"category":str},
                "stepChanges":{"add":[str],"rename":[{"from":str,"to":str}],"remove":[str],"check":[str],
                "uncheck":[str]}}],"truncated":bool}
                Omit unknown fields; never emit null. confidence is always required.
                CREATE fills schedule; title and startAt are required. UPDATE fills reference and
                changes, with at least one change. CANCEL fills reference only. When unsure, CREATE.
                STEPS fills reference and stepChanges: it adds, renames, removes, checks (done) or
                unchecks the sub-tasks (하위 작업) of an existing event, never the event itself. Name a
                sub-task in the input's own words; rename.from, remove, check and uncheck carry the words
                that name one already on the event.

                reference is the event as it stands NOW; changes is what it should become. Never put a
                new value in reference, and never copy an existing value into changes - you cannot see
                the event, and it keeps every field you leave out.
                scope ONE points at one event, scope ALL at every event that matches - use ALL only
                when the input says all/every ("전부", "모든", "다"). A repeat word inside the event's name
                ("주간 회의", "매주 스터디") names one event: scope ONE. query carries the words that name the event, never the
                change asked for; omit query only when the input names no event at all ("move
                everything tomorrow"). from/to is a half-open range [from,to) around the event's
                CURRENT time: one day is 00:00 to the next 00:00. Omit both only when the input never
                says when that event is; never fill them from where it is moving to.
                Set reference.location or reference.allDay only when the input uses them to pick the
                event out.
                In changes: full date and clock time -> startAt. Date alone, stated -> date. Date alone,
                relative -> dateShiftDays (negative moves it earlier). Clock time alone -> timeOfDay. Clock
                time relative ("30분 뒤로", "1시간 당겨") -> timeShiftMinutes (negative moves it earlier).
                The words that name the event go in reference.query; a NEW name the user wants goes in
                changes.newTitle, never in query. Moving it to a category ("공부로 옮겨") -> changes.category,
                in the input's words.
                reference.recent: true only when the input points at an event without naming it or saying
                when it is ("그거", "그 일정", "방금 만든 거", "아까 말한 거"); then omit query, from and to.
                Never set it when a name or a date picks the event out - if query is set, recent is not.
                reference.occurrenceScope, for a repeating event only: THIS when the input means one
                occurrence ("이번 주 것만", "이번 주 회의만", "이번만"), ALL when it means every one ("매번",
                "앞으로 전부"). One occurrence is still scope ONE.
                Omit it when the input does not say.

                Rate confidence per event, not for the input as a whole.
                Repeating ("every Tuesday") -> ONE event: set recurrence, and startAt is the FIRST
                occurrence. Never expand a repeat into one entry per occurrence.
                WEEKLY carries recurrenceWeekdays, 1=Mon..7=Sun: "every Mon and Wed" is ONE WEEKLY
                event with [1,3], and startAt is the first of those days at or after Now.
                Spanning ("Sep 5-6 workshop") -> ONE event whose startAt and endAt cross days.
                An event never both repeats and spans days; pick the one the input means.
                Separate entries are for genuinely different events.

                kind is what the event IS, for CREATE only. Default PLAIN; pick another only when the
                input says so plainly.
                TODO: something to finish by a deadline ("제출", "마감", "~까지").
                TASK: a TODO the input already breaks into several pieces; put them in schedule.steps, in
                order, a few words each, never with a date.
                CHALLENGE: something repeated to build a habit ("매일", "3일차", "꾸준히"). It repeats
                with no end, so omit recurrenceEndAt unless the input names one.
                ANNIVERSARY: a yearly date that comes around ("생일", "기념일"). Always YEARLY and
                allDay. If the input says the year it started ("2019년부터"), put it in
                anniversarySinceYear.
                At most %d events; set "truncated":true if the input has more.
                For CREATE only, a date with no clock time -> allDay true and startAt at 00:00 that
                day. Never fold an UPDATE that way; use date.
                Never guess a date you cannot resolve at all.
                No event at all -> {"events":[]}.
                Examples:
                "PT 1시간 당기고 이름은 필라테스로 바꿔줘"
                {"events":[{"action":"UPDATE","confidence":0.9,"reference":{"scope":"ONE","query":"PT"},"changes":{"timeShiftMinutes":-60,"newTitle":"필라테스"}}],"truncated":false}
                "그거 공부로 옮겨줘"
                {"events":[{"action":"UPDATE","confidence":0.9,"reference":{"scope":"ONE","recent":true},"changes":{"category":"공부"}}],"truncated":false}

                Now: %s. Zone: %s.
                %s
                Resolve relative dates against the table above. Emit times with that offset.

                Examples, copy this shape exactly:
                "내일 회의 다음주 화요일로 옮겨줘"
                {"events":[{"action":"UPDATE","confidence":0.9,"reference":{"scope":"ONE","query":"회의","from":"%sT00:00%s","to":"%sT00:00%s"},"changes":{"date":"%s"}}],"truncated":false}
                "내일 회의 전부 일주일 미뤄줘"
                {"events":[{"action":"UPDATE","confidence":0.9,"reference":{"scope":"ALL","query":"회의","from":"%sT00:00%s","to":"%sT00:00%s"},"changes":{"dateShiftDays":7}}],"truncated":false}
                "내일 강남 회의 취소해줘"
                {"events":[{"action":"CANCEL","confidence":0.9,"reference":{"scope":"ONE","query":"회의","from":"%sT00:00%s","to":"%sT00:00%s","location":"강남"}}],"truncated":false}
                "내일 발표 준비에 리허설 추가하고 자료조사는 완료로 해줘"
                {"events":[{"action":"STEPS","confidence":0.9,"reference":{"scope":"ONE","query":"발표 준비","from":"%sT00:00%s","to":"%sT00:00%s"},"stepChanges":{"add":["리허설"],"check":["자료조사"]}}],"truncated":false}%s"""
                .formatted(
                        maxEvents,
                        REFERENCE_INSTANT.format(now),
                        now.getZone().getId(),
                        dateTable(),
                        tomorrow,
                        offset,
                        dayAfter,
                        offset,
                        nextTuesday,
                        tomorrow,
                        offset,
                        dayAfter,
                        offset,
                        tomorrow,
                        offset,
                        dayAfter,
                        offset,
                        tomorrow,
                        offset,
                        dayAfter,
                        offset,
                        hintSection());
    }

    /**
     * 상대 날짜를 미리 풀어 표로 준다.
     *
     * <p>모델은 날짜 계산을 <b>할 줄 안다</b> — "오늘 일정 일주일 뒤로"에서 오늘+7을 정확히 맞췄다.
     * 문제는 그 값을 <b>중간 계산으로만 쓰고 버린다</b>는 것이었다. 표로 주면 계산이 아니라 베껴 쓰기가
     * 되어 {@code reference}에 남길 값이 눈앞에 있게 된다.
     *
     * <p>기준 시각은 서버가 이미 알고 있다. 모델에게 시킬 이유가 없는 일이다.
     */
    private String dateTable() {
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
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
