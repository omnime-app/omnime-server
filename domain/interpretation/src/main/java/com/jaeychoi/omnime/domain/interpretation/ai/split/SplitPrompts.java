package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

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
 * <p><b>modify-2026-10-17(변경 대상, 측정 M5).</b> AI가 적은 대상으로 운영 대상 찾기까지 돌려 쟀다({@code ModifyTargetBenchmark}, 가짜 달력
 * 26개 · 문장 54개, 두 번 같음). 나쁨(엉뚱하게 확정·정답 없는 고르기·못 찾음)의 대부분은 날짜를 말하지 않은 문장에 오늘·지금을 시간대로
 * 지어낸 것이었다 — 대상 규칙을 줄이고 "말하지 않았으면 from/to 없음, 오늘·지금을 쓰지 않음"을 더해 15 → 9. 장소를 임베딩 글로 옮기기(21)·
 * 원문으로 찾기(17)·새 시각 줄 더하기(11)는 나빠져 하지 않았다. 남은 틀림: 바꿀 새 시각을 지금 시간대로 적음, 장소 낱말이 있으면 오늘을
 * 지어냄. 1406 → 1398토큰.
 *
 * <p><b>modify-2026-10-17b(변경 지시문 다듬기).</b> 변경 시험지 50건(10-02 검사 그대로, 가르기 빼고)과 대상 측정 54건을 함께 쟀다(각 두 번).
 * "앞으로 전부"의 occurrenceScope를 되살리고, 한 일정에 변경 하나, "빠질게·안 가·쉬어"는 취소, 예시 넷(장소만 바꾸기 — 지금 시각은 대상에,
 * 날짜 없는 새 시각 — 대상은 이름만, 날짜 없는 장소, "할까 고민 중"은 변경 없음)을 더했다. 50건 44~45 → 49(남은 하나는 있는 시각을 set에
 * 베낌, 같은 값이라 해 없음), 대상 나쁨 6 → 5(관련 하한 0.82와 함께 3 → 1). 규칙 한 줄("이름은 시간이 아니다")을 더한 판은 대상은 좋아졌지만
 * 50건이 47로 흔들려 뺐다. 1398 → 1653토큰(호출당 약 +$0.00003).
 *
 * <p>영어로 둔다. 한국어 지시문은 토큰이 약 1.6배이고, 예시 문장만 한국어다.
 *
 * <p>예시의 날짜는 기준 시각에서 계산해 넣는다. 지시문이 "기준 시각의 오프셋으로 내라"고 하므로 예시도 같은 값이어야 한다.
 *
 * <p><b>글은 {@code prompts/}의 파일에 있다(2026-10-16).</b> 판 이름과 끼우는 값은 {@code prompts/catalog.yml}이 정하고({@link
 * PromptCatalog}), 쓰는 판은 DB에서 켠 것이다({@code PromptRegistry}). 여기는 어떤 조각을 어떤 순서로 잇는지만 안다 — 바뀌는 값(예시 날짜·방 글·HINT)이 맨 뒤라 접두어 캐시가 그대로다.
 * 옮길 때 글은 한 글자도 바꾸지 않았다(시험의 스냅숏이 옮기기 전 글이다).
 */
final class SplitPrompts {

    private SplitPrompts() {}

    static String router(PromptCatalog prompts, String hint) {
        return prompts.text("router") + hintSection(prompts, hint);
    }

    /** 메신저 방 묶음의 가르기 — 가르기 뒤에 단톡 규칙. */
    static String roomRouter(PromptCatalog prompts, String hint) {
        return prompts.text("router") + prompts.text("room-router") + hintSection(prompts, hint);
    }

    static String create(
            PromptCatalog prompts,
            ZonedDateTime reference,
            int maxSteps,
            int maxDescription,
            int maxItems,
            boolean room,
            String hint) {
        return create(prompts, reference, maxSteps, maxDescription, maxItems, room, false, hint);
    }

    /**
     * @param forTeam AI 대화에서 {@code @}으로 모임을 고른 새 일정이다. 함께할 멤버·신청·참여자 편집을 읽는 조각({@code create-team})을
     *     붙인다 — 고르지 않은 새 일정에는 붙이지 않아 글도 토큰도 그대로다. HINT보다 앞이다(바뀌는 값은 맨 뒤).
     */
    static String create(
            PromptCatalog prompts,
            ZonedDateTime reference,
            int maxSteps,
            int maxDescription,
            int maxItems,
            boolean room,
            boolean forTeam,
            String hint) {
        Map<String, Object> values = dates(reference);
        values.put("maxSteps", maxSteps);
        values.put("maxDescription", maxDescription);
        values.put("maxItems", maxItems);
        return prompts.text("create", values)
                + (room ? prompts.text("room-create") : "")
                + team(prompts, values, forTeam)
                + hintSection(prompts, hint);
    }

    /**
     * 유형 전용 추가 지시문(4단계). 일정·할 일은 반복이라 했으면 반복 규칙을 덧붙인다 — 챌린지·기념일은 제 지시문에 반복이 있다. 방 묶음은
     * 이 길로 오지 않는다(언제나 AI 가르기).
     */
    static String createFor(
            PromptCatalog prompts,
            String kind,
            boolean repeats,
            ZonedDateTime reference,
            int maxSteps,
            int maxDescription,
            int maxItems,
            String hint) {
        return createFor(prompts, kind, repeats, reference, maxSteps, maxDescription, maxItems, false, hint);
    }

    /** @param forTeam {@link #create(PromptCatalog, ZonedDateTime, int, int, int, boolean, boolean, String)}와 같다. */
    static String createFor(
            PromptCatalog prompts,
            String kind,
            boolean repeats,
            ZonedDateTime reference,
            int maxSteps,
            int maxDescription,
            int maxItems,
            boolean forTeam,
            String hint) {
        Map<String, Object> values = dates(reference);
        values.put("maxSteps", maxSteps);
        values.put("maxDescription", maxDescription);
        values.put("maxItems", maxItems);
        return prompts.text(createKey(kind), values)
                + (repeats && repeatable(kind) ? prompts.text("create-repeat") : "")
                + team(prompts, values, forTeam)
                + hintSection(prompts, hint);
    }

    private static String team(PromptCatalog prompts, Map<String, Object> values, boolean forTeam) {
        return forTeam ? prompts.text("create-team", values) : "";
    }

    static String createKey(String kind) {
        return "create-" + kind.toLowerCase(Locale.ROOT);
    }

    static boolean repeatable(String kind) {
        return "PLAIN".equals(kind) || "TODO".equals(kind);
    }

    static String modify(PromptCatalog prompts, ZonedDateTime reference, int maxChanges, boolean room, String hint) {
        return modify(prompts, reference, maxChanges, room, false, hint);
    }

    /**
     * @param picked 사용자가 {@code #}으로 일정을 고른 요청이다. 고른 일정을 가리키는 규칙과 맞바꾸기 예시({@code modify-picked})를
     *     뒤에 붙인다 — 고르지 않은 변경에는 붙이지 않아 글도 토큰도 그대로다
     */
    static String modify(
            PromptCatalog prompts, ZonedDateTime reference, int maxChanges, boolean room, boolean picked, String hint) {
        Map<String, Object> values = dates(reference);
        values.put("maxChanges", maxChanges);
        return prompts.text("modify", values)
                + (room ? prompts.text("room-modify") : "")
                + (picked ? prompts.text("modify-picked", values) : "")
                + hintSection(prompts, hint);
    }

    static String view(PromptCatalog prompts, ZonedDateTime reference, String hint) {
        return prompts.text("view", dates(reference)) + hintSection(prompts, hint);
    }

    /**
     * 다시 보내며 사용자가 덧붙인 한 줄. 지금 지시문과 같은 글이다 — 입력에 섞으면 모델에게는 입력이 조금 길어진 것일 뿐이라
     * 무시된다. 지시문 쪽에 자기 칸을 주고 우선순위를 못 박아야 따른다.
     */
    private static String hintSection(PromptCatalog prompts, String hint) {
        if (hint == null || hint.isBlank()) {
            return "";
        }
        return prompts.text("hint", Map.of("hint", hint.strip().replace("\"", "'")));
    }

    /** 예시의 날짜 — 기준 시각이 든 주의 요일들과 오프셋. 지시문마다 쓰는 것만 읽힌다. */
    private static Map<String, Object> dates(ZonedDateTime reference) {
        LocalDate today = reference.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        String offset = reference.getOffset().getId().equals("Z")
                ? "+00:00"
                : reference.getOffset().getId();
        Map<String, Object> values = new HashMap<>();
        values.put("sat", monday.plusDays(5));
        values.put("sun", monday.plusDays(6));
        values.put("fri", monday.plusDays(4));
        values.put("tomorrow", today.plusDays(1));
        values.put("plus2", today.plusDays(2));
        values.put("thisMon", monday);
        values.put("nextMon", monday.plusWeeks(1));
        values.put("nextTue", monday.plusWeeks(1).plusDays(1));
        values.put("offset", offset);
        return values;
    }
}
