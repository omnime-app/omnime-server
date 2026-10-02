package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * 나눈 지시문 넷 — 가르기, 추가, 변경·삭제, 보기. 예전의 하나로 된 해석 지시문(1,891토큰)이 할 일 넷을 모두
 * 설명하느라 길었던 것을, 할 일마다 자기 몫만 싣도록 나눴다(o200k_base로 가르기 512 · 추가 801 · 변경·삭제 798 · 보기 317토큰).
 *
 * <p>보기는 달력에 물은 말을 <b>찾기 조건으로만</b> 옮긴다 — 일정은 서버가 찾고 답의 문장은 앱이 쓴다. 모델은 달력을 보지 못하므로
 * 답을 지어내게 두지 않는다. 글은 2026-09-28 초안을 gemini-2.5-flash-lite로 시험한 그대로다.
 *
 * <p>글은 2026-09-28 시험(초안 v3)을 그대로 옮긴 것이다 — 지금 지시문 64% → 조합 96%(15세트), 서버 규칙을 씌우면 98%.
 * 원문과 시험 스크립트는 기획 폴더 {@code prompt-drafts-2026-09-28/}에 있다. <b>글을 고치면 판 이름을 올린다</b> — 사용량
 * 장부와 제안의 기록이 판으로 갈린다.
 *
 * <p><b>2026-09-29(router·modify 판).</b> 앞 턴(EARLIER) 예시를 서버가 실제로 싣는 여러 줄 모양({@code user: "…" -> [n] …})으로
 * 맞췄고, 변경의 {@code target}에 "지금 시각을 말했으면 하루 전체가 아니라 그 시간대"를 더했다 — "내일 10시 회의 오후 2시로"가 내일
 * 하루 전체를 범위로 내서, 내일 회의가 둘이면 사람이 골라야 했다(실측). 가르기 506 → 512, 변경 770 → 798토큰.
 *
 * <p><b>방 묶음(room-2026-09-29).</b> 메신저 방 묶음을 읽을 때는 가르기 뒤에 단톡 규칙을, 추가·변경 뒤에 THREAD 한 줄을 덧붙인다
 * — 뒤에 붙으므로 사용자가 보낸 말의 접두어 캐시는 그대로다. 단톡 규칙은 제안과 반대가 오간 끝의 합의 하나만 조각으로, 합의 안 난
 * 말·맞장구·PREVIOUS(문맥)는 조각으로 만들지 않는다. 가르기(gemini-2.5-flash-lite)가 조각 글을 "금요일 7시 강남"처럼 줄여 "다음 주"와
 * "회식"을 잃는 일이 규칙으로도 남아서(2026-09-28 실측), 추가·변경에는 그 조각이 쓴 방 글과 PREVIOUS를 THREAD로 함께 보여 빠진
 * 날짜·이름을 거기서 채우게 한다. 실측 10세트: 지금(규칙 없음) 21/29 → 규칙 20/29 → 규칙 v2 23/29. 원문은 기획 폴더
 * {@code prompt-drafts-2026-09-28/bench5*}. 변경 쪽 THREAD 안내는 추가와 다르다 — "입력이 이름을 대지 않은 건 만들지 마라"를 변경에도 두었더니
 * 조각 글이 "4시로 미뤄졌어요"로 줄면 THREAD의 "내일 3시 미팅"을 보고도 빈 답을 냈다(G10, 두 번 같음). 변경에는 THREAD에서 대상의
 * 이름·때를 가져오라고 한다.
 *
 * <p><b>modify-2026-09-29b.</b> "시각을 말했으면 그 시간대" 규칙만으로는 gemini가 하루 전체를 냈다(0/4) — 예시("내일 10시 회의 2시로" →
 * 10시대)를 더하니 대화 10세트 20/20. 변경 790 → 871토큰(지시문 글 그대로 셈).
 *
 * <p><b>create-2026-09-29(여정 코스).</b> 새 여정 제안이 코스를 담게 되면서 코스 한 곳마다 날({@code day})을 받는다 — "둘째 날",
 * "토요일"은 다른 날짜처럼 REFERENCE 표로 푼다. 곳을 말하지 않은 여행("3박 4일 제주 여행")도 코스 없는 여정이고, 입력이 말하지 않은
 * 곳은 지어내지도 권하지도 않는다. 예시는 날이 둘인 여정으로 바꿨다(날을 대지 않은 곳은 서버가 첫 날에 둔다). 추가 801 → 877토큰
 * (지시문 글 그대로 셈, 예시 날짜를 채운 뒤). 실제 모델로는 아직 시험하지 않았다.
 *
 * <p><b>router-2026-09-29b · modify-2026-09-29c(코스 고치기).</b> 있는 여정의 코스를 고치는 {@code COURSE}를 더했다 — 곳을 더하고,
 * 날·시각·이름·장소를 바꾸고, 뺀다. 여행 이름만 {@code target.query}에 두고(코스의 날은 곳의 날이지 여정을 찾는 기간이 아니다), 이름
 * 없이 곳만 말하면 target을 비운다 — 그 곳을 가진 여정은 서버가 찾는다. 모델은 있는 여정의 기간을 모르므로 "둘째 날"은 날짜가 아니라
 * 몇째 날(수)로 받는다. 곳 모양은 {@code stop} 한 줄로 정의해 세 목록이 함께 쓴다. 가르기는 하위 작업 줄에 코스를 얹어 한 줄만
 * 늘렸다. 가르기 512 → 544, 변경 871 → 1128토큰(o200k_base, 지시문 글 그대로 셈). 실제 모델로는 아직 시험하지 않았다.
 *
 * <p><b>create-2026-09-29b · modify-2026-09-29d(실측 2026-09-28, 한도 50원 중 27원).</b> 운영 조합으로 20세트(여정 추가 5 · 보통 추가
 * 회귀 3 · 변경 회귀 5 · 코스 고치기 7): 44/49 → 48/49. 코스 예시가 하나("강릉 여행")뿐이라 모델이 여정 이름을 지어내 베끼고("경포대는
 * 첫날로" → 강릉 여행), 빼기를 바꾸기로 적고, "초당 순두부 빼줘"를 일정 취소로 읽었다 — 이름을 바꾼 예시 둘(더하기+시각, 여정 이름
 * 없는 빼기+날 옮기기)과 "빼줘는 코스 빼기, 취소는 일정 전체"로 고쳤다. 추가는 날을 말하지 않은 곳을 모델이 날마다 나눠 적어,
 * 날 없는 곳을 예시에 넣었다(남은 틀림: 첫 곳에 첫 날을 적기도 한다 — 날 없는 곳이 하나라도 있으면 서버가 애매함으로 묻는다).
 * 추가 857 → 879, 변경 1128 → 1225토큰(지시문 글 그대로 셈). 원문 {@code prompt-drafts-2026-09-28/bench6*}.
 *
 * <p><b>create-2026-10-02(할 일의 여는 날 · 종류 경계).</b> "모집 기간 10.01 ~ 10.15 23:59까지"가 마감 하루로만 잡혔다 — 할 일은
 * 마감 하나만 쓰라고 시켜서 여는 날을 버렸다. 여는 날을 말하면 {@code startAt}도 받는다(서버가 종일 기간으로 옮긴다). 같은 날
 * 종류별 엣지 50건(gpt-4.1-mini)으로 경계를 함께 다듬었다: 여는 날만 있는 일·며칠 열리는 행사는 기본, 내 일이 아닌 "~까지"는 할 일
 * 아님, 말하지 않은 반복·간격 반복("격일")은 붙이지 않음, "하루 세 번"은 매일, 100일·생일 파티·생신 식사는 기본, 기념일은 다음
 * 날짜(2월 29일 → 다음 윤년)·N주년에서 시작 연도, 날을 말하지 않은 약속·여행은 만들지 않음, 하위 작업은 이름만. 고치기 전 36/50 →
 * 49/50 · 48/50(같은 지시문 두 번). 남은 틀림: 음력 날짜를 양력으로 바꾼다(규칙·예시로도 안 고쳐짐, 메모의 "음력 M월 D일"은 남는다),
 * 날짜 없는 여행을 오늘로 잡을 때가 있다. 추가 899 → 1390토큰(o200k_base). 원문은 기획 폴더 {@code 2026-10-02/todo-period-bench/}.
 *
 * <p><b>router-2026-10-02 · modify-2026-10-02(변경·삭제 엣지 50건, gemini-2.5-flash-lite).</b> 가르기 → 변경을 운영처럼 이어 불러 쟀다.
 * 옮겨 갈 날("내일로", "다음 주 월요일로")을 며칠 밀기로 읽어 날짜가 틀렸다 — 그 날은 {@code date}, 양만 말한 것("하루 미뤄")만
 * {@code dateShiftDays}로 갈랐다. 반복의 "~만 / 앞으로"는 {@code target.occurrenceScope}(scope 아님)라고 못 박고, "할까·고민 중"은
 * 바꾸지 않으며, 하위 작업은 끝냄 → check · "빼줘" → remove · 대상은 할 일 이름만 · 할 일 전체 끝은 변경 없음, 코스는 할 일의 하위 작업이
 * 아니다. 가르기에는 이름과 바꿀 것을 함께 말한 있는 일정은 MODIFY, "취소하고 대신"은 두 조각, 정하지 않은 말은 조각 없음을 더했다.
 * 39/50 → 45/50(두 번 같음). 예시("앞으로 전부")·문구 덧붙이기는 다른 경우를 흔들어 뺐다 — flash-lite는 규칙 한 줄에 이웃 규칙이 흔들린다.
 * 모델이 target 밖에 적는 occurrenceScope와 하위 작업만 든 UPDATE는 서버가 받아 준다({@code SplitScheduleReader.changeEvent}). 남은 틀림:
 * "건강검진 오전 9시로"를 새 일정으로 가름, "다음 주 요가만"을 앞으로 전부로, "이번만 빠질게"를 뜻 없는 UPDATE로, 한 여행의 두 코스
 * 고치기를 둘로 나누며 곳 이름을 여행 이름에 둠, 있는 시각을 set에 베낌(값이 같아 해는 없다). 가르기 544 → 619, 변경 1225 → 1390토큰.
 *
 * <p>영어로 둔다. 한국어 지시문은 토큰이 약 1.6배이고, 예시 문장만 한국어다.
 *
 * <p>예시의 날짜는 기준 시각에서 계산해 넣는다. 지시문이 "기준 시각의 오프셋으로 내라"고 하므로 예시도 같은 값이어야 한다.
 */
final class SplitPrompts {

    static final String ROUTER_VERSION = "router-2026-10-02";
    static final String ROOM_VERSION = "room-2026-09-29";
    static final String CREATE_VERSION = "create-2026-10-02";
    static final String MODIFY_VERSION = "modify-2026-10-02";
    static final String VIEW_VERSION = "view-2026-09-28";

    private static final String ROUTER =
            """
                Split the user's input into pieces, one job per piece. JSON only:
                {"pieces":[{"job":"VIEW|CREATE|MODIFY","text":str,"messages":["m1"],"refs":[int]}],"none":bool}
                Jobs:
                VIEW: the user asks what is on the calendar ("뭐 있어", "뭐해", "언제야", "남은 할 일").
                CREATE: a new event, to-do, habit, anniversary or trip to add.
                MODIFY: change, move, rename, cancel or delete an event, or add/check its sub-tasks (하위 작업).
                Rules:
                - text copies the user's own words for that piece. Never rewrite, translate or add facts.
                - A piece may join words from several messages when they are one thought ("내일 치과" + "3시에"). List every message it uses.
                - refs: numbers from EARLIER when the piece points at one of them ("그거", "아니 4시로", "2번", "방금 거"). Omit when it names a new event.
                - A reply that corrects a suggestion still pending in EARLIER is MODIFY with that ref.
                - Adding, renaming or checking sub-tasks of an existing item ("보고서에 표 그리기 추가", "초안은 완료로"), or adding, moving or dropping stops of an existing trip ("강릉 여행에 경포대 추가", "초당 순두부 빼줘"), is MODIFY, never CREATE.
                - Several changes to the same item stay in ONE piece.
                - An item the user already has, named with a change ("주간 회의 이름 스프린트 리뷰로", "치과 4시로"), is MODIFY.
                - A replacement ("점심 취소하고 대신 은행") is two pieces: MODIFY for the old, CREATE for the new.
                - Photos go with the CREATE piece unless the words say otherwise.
                - Small talk, thanks, questions about the app, undecided thoughts ("취소할까 고민 중") -> no piece.
                - At most 3 pieces, in the order the user said them.
                - Nothing to do at all -> {"pieces":[],"none":true}.
                Examples
                "보고서에 표 그리기 추가하고 초안은 완료로 해줘"
                {"pieces":[{"job":"MODIFY","text":"보고서에 표 그리기 추가하고 초안은 완료로 해줘","messages":["m1"]}],"none":false}
                EARLIER
                user: "내일 치과" -> [1] 치과 · 2026-09-29 all day · pending
                m1 "3시에" m2 "그리고 금요일 저녁엔 민지랑 밥"
                {"pieces":[{"job":"MODIFY","text":"3시에","messages":["m1"],"refs":[1]},{"job":"CREATE","text":"금요일 저녁엔 민지랑 밥","messages":["m2"]}],"none":false}
                """;

    private static final String ROOM =
            """
                Group chat mode: several people talk (A, B, C...). Read the whole thread before deciding.
                - When people agree on a plan after proposals and counter-proposals, make ONE piece with the FINAL plan. messages lists every message that shaped it, including the proposals it replaced.
                - The piece text must stand alone: join their words into one line with the event's name and every date, time and place word of the final plan, even when they came from earlier messages or PREVIOUS ("다음 주" + "금요일 7시 강남" + "회식" -> "다음 주 금요일 7시 강남 회식").
                - Replies that agree ("ㅇㅋ", "좋아요", "저도요", "가능") belong to the piece they answer. They are never pieces of their own.
                - One announcement of an event with a date ("[공지] 10월 10일 2시 전체 회의") is CREATE.
                - A question or invitation ("갈 사람?", "어때?") with no agreement yet is not a piece.
                - A proposal nobody agreed to, or one replaced later ("안 돼요", "그럼 금요일"), is not a piece.
                - PREVIOUS lines are context only: never make a piece from them alone.
                - There is no EARLIER here: never set refs.
                - Never make VIEW pieces. Jokes, reactions and small talk ("ㅋㅋ", "점심 뭐 먹지") are not pieces.
                """;

    private static final String ROOM_CREATE =
            """
                THREAD, when present, is the group chat the input was taken from (A, B, C are people; lines without m-numbers came before). Use it only to fill in the dates, names and places the input leaves out. Never add items the input does not name.
                """;

    private static final String ROOM_MODIFY =
            """
                THREAD, when present, is the group chat the input was taken from (A, B, C are people; lines without m-numbers came before). The input may be cut short ("4시로 미뤄졌어요"): take the name, date and time of the item it changes from THREAD. Never change items THREAD does not tie to the input.
                """;

    private static final String CREATE =
            """
                Turn the input into new calendar items. JSON only:
                {"items":[{"kind":"PLAIN|TODO|CHALLENGE|ANNIVERSARY|ITINERARY","confidence":0..1,"title":str,
                "startAt":iso,"endAt":iso,"allDay":bool,"location":str,"description":str,
                "dueAt":iso,"steps":[str],
                "recurrence":"DAILY|WEEKLY|MONTHLY|YEARLY","recurrenceWeekdays":[1..7],"recurrenceEndAt":iso,
                "sinceYear":int,
                "stops":[{"day":"YYYY-MM-DD","at":"HH:mm","title":str,"place":str}]}],"truncated":bool}
                Omit unknown fields; never emit null. title is always required.
                Pick kind by what the item IS. Default PLAIN.
                PLAIN: an appointment, a meeting, or an event that runs for days (축제, 전시). Something that only begins on a day, with no deadline ("~부터 시작", "접수 시작"), is PLAIN on that day. startAt required. No end -> endAt = startAt + 1 hour. Date without clock time -> allDay true, startAt 00:00.
                TODO: something the user has to finish ("제출", "마감", "~까지"). dueAt is the deadline; omit it if none. startAt only when the input says when it opens or begins ("10.01 ~ 10.15", "모집 기간", "~부터"); never endAt. If the input already breaks it into pieces, put them in steps, in order, a few words each, names only ("월요일 초안" -> "초안"), at most %d.
                CHALLENGE: something repeated to build a habit ("매일", "주 3회", "30일 동안"). Only when the input says it repeats; never invent a repeat. An interval repeat ("격일", "이틀마다") -> no recurrence, say it in description. "하루 세 번" is DAILY; "평일", "주말 빼고" are WEEKLY 1-5. recurrence required; startAt is the first day; recurrenceEndAt only when the input names an end or a length.
                ANNIVERSARY: a date that comes back every year ("생일", "기념일"). allDay, YEARLY. startAt is its next date (2월 29일 -> the next leap year). sinceYear only when the input gives that year or it follows ("10주년" -> 10 years back), never the current year. A one-time count ("100일", "D+") is PLAIN. A party or meal for it ("생일 파티", "생신 식사") is PLAIN at its time. Lunar ("음력"): never convert; startAt takes the month and day as written, and description says "음력 M월 D일".
                ITINERARY: a trip or outing the user goes on, over one or more days ("여행", "코스", "3박 4일", "→", "보러 내려가"). An event that merely runs for days is PLAIN. allDay; startAt/endAt are the days it covers. A trip that names no places is still ITINERARY, with no stops. startAt only from a date the input names; none -> no item, never today ("첫날", "둘째 날" alone are not dates).
                stops: only places the input names, in order; never invent or suggest one. day is the stop's date, resolved like other dates ("둘째 날", "토요일"); omit it if the input does not say — never spread stops over the days yourself. at only when a clock time is given.
                Repeating -> ONE item with recurrence; startAt is the first occurrence at or after the reference time; never one item per occurrence. WEEKLY carries recurrenceWeekdays, 1=Mon..7=Sun.
                Spanning days -> ONE item whose startAt and endAt cross days.
                Place words (강남, 스타벅스, 회의실 A) go to location, never into title; location holds only a place, never an occasion ("생신", "회식").
                description: only details the input gives that fit no other field, at most %d characters.
                Photos: read every event the picture shows (invitations, timetables, booking screens). A timetable row that repeats weekly is ONE WEEKLY item.
                Resolve relative dates against the reference time of the message they came from. Every day the input names ("어제", "2월 29일", a lunar date) is a date. Never guess a day the input does not name: an appointment or trip with no day at all ("다음 주 중에", "3박 4일" alone) -> no item, never today.
                At most %d items; set "truncated":true if there are more.
                Examples
                "토요일부터 1박 2일 강릉, 10시 안목 카페, 일요일 초당 순두부, 경포대도 가 볼래" -> {"items":[{"kind":"ITINERARY","confidence":0.9,"title":"강릉","startAt":"<Sat>T00:00<off>","endAt":"<next Mon>T00:00<off>","allDay":true,"stops":[{"day":"<Sat>","at":"10:00","title":"안목 카페","place":"안목"},{"day":"<Sun>","title":"초당 순두부","place":"초당"},{"title":"경포대"}]}],"truncated":false}
                "금요일까지 보고서: 초안, 검토, 표" -> {"items":[{"kind":"TODO","confidence":0.9,"title":"보고서","dueAt":"<Fri>T23:59<off>","steps":["초안","검토","표"]}],"truncated":false}
                "제주 3박 4일: 첫날 협재, 둘째 날 우도" -> {"items":[],"truncated":false}
                "지원서 접수 내일부터 다음 주 월요일까지" -> {"items":[{"kind":"TODO","confidence":0.9,"title":"지원서 접수","startAt":"<tomorrow>T00:00<off>","dueAt":"<next Mon>T23:59<off>"}],"truncated":false}
                """;

    private static final String MODIFY =
            """
                Turn the input into changes to existing calendar items. JSON only:
                {"changes":[{"action":"UPDATE|CANCEL|STEPS|COURSE","confidence":0..1,
                "target":{"ref":int,"scope":"ONE|ALL","query":str,"from":iso,"to":iso,"location":str,"allDay":bool,"occurrenceScope":"THIS|ALL"},
                "set":{"startAt":iso,"date":"YYYY-MM-DD","dateShiftDays":int,"timeOfDay":"HH:mm","timeShiftMinutes":int,"endAt":iso,"location":str,"allDay":bool,"newTitle":str,"category":str},
                "steps":{"add":[str],"rename":[{"from":str,"to":str}],"remove":[str],"check":[str],"uncheck":[str]},
                "course":{"add":[stop],"change":[{"stop":stop,"set":stop}],"remove":[stop]}}],"truncated":bool}
                stop = {"day":"YYYY-MM-DD"|int,"at":"HH:mm","title":str,"place":str}
                Omit unknown fields; never emit null.
                target says which item. If the input points at an item listed in EARLIER ("그거", "2번", "아니 4시로"), set target.ref to its number and nothing else in target. Otherwise describe it: query = the words that name it (never the change), from/to = a half-open range around its CURRENT time (a stated clock time -> that hour, not the whole day), location/allDay only when used to pick it out.
                You never see the calendar. target describes the item as it is NOW; set is what it becomes. Never copy an existing value into set. Only changes the user decided: "할까", "고민 중" or a question -> no change.
                scope ALL only for "전부", "모든", "다". A repeat word inside a name ("주간 회의") names one item.
                target.occurrenceScope for a repeating item only: THIS for "이번만", "다음 주 것만", "~만"; ALL for "앞으로", "앞으로 전부" (that is occurrenceScope, not scope). Omit when not said.
                UPDATE needs at least one field in set. Setting a clock time on an all-day item also sets allDay false. Full date and time -> startAt. The day it moves to ("내일로", "목요일로", "다음 주 월요일로", "10월 9일로") -> date, resolved like other dates. A shift by an amount ("하루 미뤄", "이틀 당겨") -> dateShiftDays. Clock time -> timeOfDay. Relative time ("30분 뒤로") -> timeShiftMinutes. A new name -> newTitle. Another category ("공부로 옮겨") -> category, in the input's words.
                CANCEL: the item is off ("취소", "지워", "안 해"). target only.
                STEPS: sub-tasks (하위 작업) of a to-do, never the item itself. A sub-task done ("초안 끝났어") -> check; dropped ("리허설 빼줘") -> remove. target.query = the to-do's name only ("보고서"), never a sub-task. Name sub-tasks exactly as said, without "하위 작업"; check and uncheck carry only the sub-task's name, never "완료" or "끝". The whole to-do done ("보고서 다 끝냈어") -> no change.
                COURSE: stops (places) in a trip's course, never the trip itself and never a to-do's sub-tasks: add, move, rename or drop them. target.query = the trip's name only, never from/to; no trip named -> omit target, never guess one. Dropping a place ("빼줘") is COURSE remove, not CANCEL — CANCEL is for a whole event. change.stop and remove name the place in the input's words, with day/at only when said to pick it out; set holds only what changes. day is a date, or the trip's day number ("첫날" 1, "둘째 날" 2).
                Resolve relative dates against the reference time of the message they came from.
                At most %d changes; set "truncated":true if there are more.
                Examples
                EARLIER
                user: "내일 3시 치과" -> [1] 치과 · 2026-09-29 15:00-16:00 · pending
                "아니 4시로" -> {"changes":[{"action":"UPDATE","confidence":0.95,"target":{"ref":1},"set":{"timeOfDay":"16:00"}}],"truncated":false}
                "내일 10시 회의 2시로" -> {"changes":[{"action":"UPDATE","confidence":0.9,"target":{"scope":"ONE","query":"회의","from":"<tomorrow>T10:00<off>","to":"<tomorrow>T11:00<off>"},"set":{"timeOfDay":"14:00"}}],"truncated":false}
                "PT 1시간 당기고 이름은 필라테스로" -> {"changes":[{"action":"UPDATE","confidence":0.9,"target":{"scope":"ONE","query":"PT"},"set":{"timeShiftMinutes":-60,"newTitle":"필라테스"}}],"truncated":false}
                "내일 강남 회의 취소" -> {"changes":[{"action":"CANCEL","confidence":0.9,"target":{"scope":"ONE","query":"회의","from":"<tomorrow>T00:00<off>","to":"<+2>T00:00<off>","location":"강남"}}],"truncated":false}
                "제주 여행 둘째 날 3시에 섭지코지 추가하고 협재 해변은 11시로" -> {"changes":[{"action":"COURSE","confidence":0.9,"target":{"query":"제주 여행"},"course":{"add":[{"day":2,"at":"15:00","title":"섭지코지"}],"change":[{"stop":{"title":"협재 해변"},"set":{"at":"11:00"}}]}}],"truncated":false}
                "밀면집은 빼고 광안리는 첫날로" -> {"changes":[{"action":"COURSE","confidence":0.9,"course":{"remove":[{"title":"밀면집"}],"change":[{"stop":{"title":"광안리"},"set":{"day":1}}]}}],"truncated":false}
                """;

    private static final String VIEW =
            """
                Turn a question about the user's calendar into search conditions. JSON only:
                {"from":"YYYY-MM-DD","to":"YYYY-MM-DD","kinds":["PLAIN|TODO|CHALLENGE|ANNIVERSARY|ITINERARY"],"query":str,"status":"OPEN|DONE","next":bool}
                Rules:
                - from/to is a half-open day range [from,to). One day: to = the next day.
                - Omit kinds for every kind. "할 일" -> TODO, "챌린지/습관" -> CHALLENGE, "생일/기념일" -> ANNIVERSARY, "여행/코스" -> ITINERARY.
                - query: words that name the events ("치과", "회의"), only when the question names them.
                - status OPEN for "남은/안 한", DONE for "끝낸/한 거". Omit otherwise.
                - next true for "다음 ~ 언제", "언제야": the first match from now on; omit from/to then.
                - Never answer the question. Never list events. Only conditions.
                Examples
                "다음 주 월요일에 뭐해?" -> {"from":"<next Mon>","to":"<next Tue>"}
                "이번 주 남은 할 일" -> {"from":"<this Mon>","to":"<next Mon>","kinds":["TODO"],"status":"OPEN"}
                "다음 치과 언제야?" -> {"query":"치과","next":true}
                """;

    private SplitPrompts() {}

    static String router(String hint) {
        return ROUTER + hintSection(hint);
    }

    /** 메신저 방 묶음의 가르기 — 가르기 뒤에 단톡 규칙. */
    static String roomRouter(String hint) {
        return ROUTER + ROOM + hintSection(hint);
    }

    static String create(
            ZonedDateTime reference, int maxSteps, int maxDescription, int maxItems, boolean room, String hint) {
        return withDates(CREATE.formatted(maxSteps, maxDescription, maxItems), reference)
                + (room ? ROOM_CREATE : "")
                + hintSection(hint);
    }

    static String modify(ZonedDateTime reference, int maxChanges, boolean room, String hint) {
        return withDates(MODIFY.formatted(maxChanges), reference) + (room ? ROOM_MODIFY : "") + hintSection(hint);
    }

    static String view(ZonedDateTime reference, String hint) {
        return withDates(VIEW, reference) + hintSection(hint);
    }

    /**
     * 다시 보내며 사용자가 덧붙인 한 줄. 지금 지시문과 같은 글이다 — 입력에 섞으면 모델에게는 입력이 조금 길어진 것일 뿐이라
     * 무시된다. 지시문 쪽에 자기 칸을 주고 우선순위를 못 박아야 따른다.
     */
    private static String hintSection(String hint) {
        if (hint == null || hint.isBlank()) {
            return "";
        }
        return """

                HINT from the user, correcting how you read this input last time:
                "%s"
                The HINT outranks your own reading. Where they disagree, follow the HINT.
                """
                .formatted(hint.strip().replace("\"", "'"));
    }

    private static String withDates(String text, ZonedDateTime reference) {
        LocalDate today = reference.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        String offset = reference.getOffset().getId().equals("Z")
                ? "+00:00"
                : reference.getOffset().getId();
        return text.replace("<Sat>", monday.plusDays(5).toString())
                .replace("<Sun>", monday.plusDays(6).toString())
                .replace("<Fri>", monday.plusDays(4).toString())
                .replace("<tomorrow>", today.plusDays(1).toString())
                .replace("<+2>", today.plusDays(2).toString())
                .replace("<this Mon>", monday.toString())
                .replace("<next Mon>", monday.plusWeeks(1).toString())
                .replace("<next Tue>", monday.plusWeeks(1).plusDays(1).toString())
                .replace("<off>", offset);
    }
}
