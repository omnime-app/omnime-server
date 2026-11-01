package com.jaeychoi.omnime.app.api.golden;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;

import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 응답 대조(설계 14절 L4)가 회원마다 부르는 읽기 — 앱 화면이 부르는 GET, 읽기만 하는 POST, Omni 읽기 도구. <b>목록은 여기 한 곳이다.</b> 재설계가
 * 건드리는 일정·모임·근무표·근무·수정 기록·알림 설정을 고르고(api/API.md에서), 쓰기·결제·관리자·외부 연동 콜백은 뺐다.
 *
 * <p>POST는 API.md가 "아무것도 바꾸지 않는다·저장하지 않는다"고 적은 것만 넣는다(겹침 확인·여러 개 조회·회차 수정 미리 보기·초대/공유 링크 미리 보기).
 * 이름이 읽기 같아도 상태를 바꾸는 것은 뺐다 — {@code POST /v1/schedules/external-calendar-pairs}는 짝을 적고,
 * {@code POST /v1/rosters/{id}/open-requests}는 신청을 열고 알림을 보낸다. 초대 미리 보기는 토큰만 보낸다(코드는 틀리면 사용자마다 횟수를 센다 — 상태가 바뀐다).
 *
 * <p>id는 고정 데이터({@code prod-shape/world.sql})의 것이다. 회원 여덟이 모두 같은 목록을 부른다 — 볼 수 없는 것의 404·403도 대조 대상이다(누가 무엇을
 * 보나가 재설계에서 바뀌면 안 된다).
 */
final class GoldenReads {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 회원(파일 이름에 쓰는 키 → id). 고정 데이터 머리말의 사람 여덟. */
    static final Map<String, String> VIEWERS = Map.of(
            "u01-jisu", user(1),
            "u02-minji", user(2),
            "u03-seoyeon", user(3),
            "u04-junho", user(4),
            "u05-haeun", user(5),
            "u06-doyun", user(6),
            "u07-outsider", user(7),
            "u08-withdrawing", user(8));

    static final String CAFE = team(1);
    static final String PUBLISHED = roster(1);
    static final String REQUESTING = roster(2);
    static final String DELETED_ROSTER = roster(3);
    static final String UNPUBLISHED = roster(4);
    static final String CHOOSING = roster(5);

    /** 앱 읽기 하나. {@code name}이 파일 이름이다. {@code body}는 POST의 JSON 본문(GET은 null). */
    record HttpRead(String name, String method, String path, String body) {

        HttpRead(String name, String path) {
            this(name, "GET", path, null);
        }

        static HttpRead post(String name, String path, String body) {
            return new HttpRead(name, "POST", path, body);
        }
    }

    /**
     * Omni 읽기 도구 하나. {@code refs}의 값은 고정 데이터 id — 부르기 전에 그 회원의 대화에 참조로 올리고 인자의 {@code "@이름"}을 그 참조로 바꾼다.
     */
    record ToolRead(String name, AgentDefinition agent, String tool, String arguments, Map<String, Ref> refs) {}

    record Ref(EntityKind kind, String id) {}

    private GoldenReads() {}

    static List<HttpRead> http(LocalDate anchor, SortedSet<String> fixtureIds) {
        List<HttpRead> reads = new ArrayList<>();
        String from = instant(anchor.minusDays(31));
        String to = instant(anchor.plusDays(46));
        // ---- 일정: 달력·회차·목록·검색·밀린 일
        reads.add(new HttpRead("schedules-range", "/v1/schedules/range?from=" + from + "&to=" + to));
        reads.add(new HttpRead("schedules-occurrences", "/v1/schedules/occurrences?from=" + from + "&to=" + to));
        reads.add(new HttpRead("schedules-page", "/v1/schedules?from=" + from + "&limit=100"));
        reads.add(new HttpRead("schedules-search-all", "/v1/schedules/search?limit=100"));
        reads.add(new HttpRead("schedules-search-q-shift", "/v1/schedules/search?q=근무&limit=100"));
        reads.add(new HttpRead("schedules-search-q-cafe", "/v1/schedules/search?q=카페&limit=100"));
        reads.add(new HttpRead("schedules-search-upcoming", "/v1/schedules/search?period=UPCOMING&limit=100"));
        reads.add(new HttpRead("schedules-search-past", "/v1/schedules/search?period=PAST&limit=100"));
        reads.add(new HttpRead("schedules-search-shared", "/v1/schedules/search?shared=true&limit=100"));
        reads.add(new HttpRead(
                "schedules-search-category-todo",
                "/v1/schedules/search?categoryId=ca000001-0000-4000-8000-000000000002&limit=100"));
        reads.add(new HttpRead(
                "schedules-search-category-shift",
                "/v1/schedules/search?categoryId=ca000002-0000-4000-8000-000000000006&limit=100"));
        reads.add(new HttpRead("schedules-overdue", "/v1/schedules/overdue?asOf=" + instant(anchor.plusDays(1))));
        // ---- 일정 하나씩: 상세는 고정 데이터의 일정 전부(지운 것·남의 것 포함 — 404도 대조한다)
        for (String id : fixtureIds) {
            if (id.startsWith("5c")) {
                reads.add(new HttpRead("schedule-" + id.substring(30), "/v1/schedules/" + id));
            }
        }
        for (String id :
                List.of(schedule(113), schedule(114), schedule(401), schedule(402), schedule(501), schedule(508))) {
            reads.add(new HttpRead(
                    "schedule-" + id.substring(30) + "-edit-history", "/v1/schedules/" + id + "/edit-history"));
        }
        for (String id : List.of(schedule(113), schedule(114), schedule(106))) {
            reads.add(new HttpRead("schedule-" + id.substring(30) + "-sharing", "/v1/schedules/" + id + "/sharing"));
        }
        reads.add(new HttpRead(
                "schedule-402-team-applications", "/v1/schedules/" + schedule(402) + "/team/applications"));
        for (String id : List.of(schedule(401), schedule(402), schedule(404))) {
            reads.add(new HttpRead(
                    "schedule-" + id.substring(30) + "-team-responses", "/v1/schedules/" + id + "/team/responses"));
        }
        // ---- 종류·근무 시간대
        reads.add(new HttpRead("categories", "/v1/categories"));
        reads.add(new HttpRead("categories-shared", "/v1/categories/shared"));
        reads.add(new HttpRead(
                "category-minji-shift-types", "/v1/categories/ca000002-0000-4000-8000-000000000006/shift-types"));
        reads.add(new HttpRead(
                "category-minji-side-shift-types", "/v1/categories/ca000002-0000-4000-8000-000000000007/shift-types"));
        reads.add(new HttpRead(
                "category-jisu-plain-type-change-shift",
                "/v1/categories/ca000001-0000-4000-8000-000000000001/type-change?to=SHIFT"));
        reads.add(new HttpRead(
                "category-minji-shift-type-change-plain",
                "/v1/categories/ca000002-0000-4000-8000-000000000006/type-change?to=PLAIN"));
        // ---- 나·설정·공유
        reads.add(new HttpRead("me", "/v1/me"));
        reads.add(new HttpRead("me-notification-settings", "/v1/me/notification-settings"));
        reads.add(new HttpRead("me-automation-settings", "/v1/me/automation-settings"));
        reads.add(new HttpRead("me-plan", "/v1/me/plan"));
        reads.add(new HttpRead("me-sharing-owned", "/v1/me/sharing?side=OWNED&limit=50"));
        reads.add(new HttpRead("me-sharing-received", "/v1/me/sharing?side=RECEIVED&limit=50"));
        reads.add(new HttpRead("me-sharing-summary", "/v1/me/sharing/summary"));
        reads.add(new HttpRead("me-team-requests", "/v1/me/team-requests"));
        // ---- 캘린더 짝(출처)
        reads.add(new HttpRead("calendar-sync-apple-pairs", "/v1/calendar-sync/apple_local/pairs"));
        reads.add(new HttpRead("calendar-sync-apple-state", "/v1/calendar-sync/apple_local/state"));
        reads.add(new HttpRead("calendar-account-naver", "/v1/calendar-sync/accounts/naver_calendar"));
        // ---- 모임: 진행·끝남·삭제 대기·숨김·숨김+삭제 대기·완전 삭제(행 없음)
        reads.add(new HttpRead("teams", "/v1/teams"));
        for (int n = 1; n <= 7; n++) {
            String team = team(n);
            String key = "team-0" + n;
            reads.add(new HttpRead(key, "/v1/teams/" + team));
            reads.add(new HttpRead(key + "-members", "/v1/teams/" + team + "/members"));
            reads.add(new HttpRead(
                    key + "-schedules-upcoming", "/v1/teams/" + team + "/schedules?scope=UPCOMING&limit=50"));
            reads.add(new HttpRead(key + "-schedules-past", "/v1/teams/" + team + "/schedules?scope=PAST&limit=50"));
            reads.add(new HttpRead(key + "-time-polls", "/v1/teams/" + team + "/time-polls"));
            reads.add(new HttpRead(key + "-leave-preview", "/v1/teams/" + team + "/leave-preview"));
        }
        reads.add(new HttpRead("team-01-invite", "/v1/teams/" + CAFE + "/invite"));
        reads.add(new HttpRead("team-01-join-requests", "/v1/teams/" + CAFE + "/join-requests"));
        reads.add(new HttpRead("team-01-proposals", "/v1/teams/" + CAFE + "/proposals"));
        for (int n = 1; n <= 3; n++) {
            reads.add(new HttpRead("time-poll-0" + n, "/v1/time-polls/" + poll(n)));
        }
        // ---- 근무표: 모임 쪽
        reads.add(new HttpRead("team-01-rosters", "/v1/teams/" + CAFE + "/rosters"));
        reads.add(new HttpRead("team-01-roster-people", "/v1/teams/" + CAFE + "/roster-people"));
        reads.add(new HttpRead("team-01-roster-cards", "/v1/teams/" + CAFE + "/roster-cards"));
        reads.add(new HttpRead("team-01-roster-swaps-mine", "/v1/teams/" + CAFE + "/roster-swaps/mine"));
        reads.add(new HttpRead("team-01-roster-templates", "/v1/teams/" + CAFE + "/roster-templates"));
        reads.add(new HttpRead(
                "team-01-roster-template-01",
                "/v1/teams/" + CAFE + "/roster-templates/7a000000-0000-4000-8000-000000000001"));
        // ---- 근무표 하나씩(게시됨·신청 받는 중·지움)
        for (String roster : List.of(PUBLISHED, REQUESTING, DELETED_ROSTER, UNPUBLISHED, CHOOSING)) {
            String key = "roster-" + roster.substring(34);
            String base = "/v1/rosters/" + roster;
            reads.add(new HttpRead(key, base));
            reads.add(new HttpRead(key + "-published", base + "/published"));
            reads.add(new HttpRead(key + "-me", base + "/me"));
            reads.add(new HttpRead(key + "-warnings", base + "/warnings"));
            reads.add(new HttpRead(key + "-precheck", base + "/precheck"));
            reads.add(new HttpRead(key + "-solve-runs-latest", base + "/solve-runs/latest"));
            reads.add(new HttpRead(key + "-requests", base + "/requests"));
            reads.add(new HttpRead(key + "-requests-me", base + "/requests/me"));
            reads.add(new HttpRead(key + "-requests-minji", base + "/requests/" + user(2)));
            reads.add(new HttpRead(key + "-asks", base + "/asks"));
            reads.add(new HttpRead(key + "-swaps", base + "/swaps"));
        }
        String base = "/v1/rosters/" + PUBLISHED;
        for (int day : List.of(-5, -3, -1, 0, 1, 4, 5, 6)) {
            reads.add(new HttpRead("roster-01-day-" + signed(day), base + "/day?date=" + anchor.plusDays(day)));
        }
        reads.add(new HttpRead(
                "roster-01-cell-candidates-d+6-close",
                base + "/candidates?date=" + anchor.plusDays(6) + "&shiftId=close&positionId=cashier"));
        reads.add(new HttpRead(
                "roster-01-cell-candidates-d+1-open",
                base + "/candidates?date=" + anchor.plusDays(1) + "&shiftId=open"));
        reads.add(new HttpRead("roster-01-candidate-01", base + "/candidates/cd000000-0000-4000-8000-000000000001"));
        reads.add(new HttpRead("roster-01-candidate-02", base + "/candidates/cd000000-0000-4000-8000-000000000002"));
        reads.add(new HttpRead("roster-01-solve-run-01", base + "/solve-runs/50000000-0000-4000-8000-000000000001"));
        reads.add(new HttpRead("roster-01-solve-run-02", base + "/solve-runs/50000000-0000-4000-8000-000000000002"));
        reads.add(new HttpRead(
                "roster-01-swap-candidates-give-d+4",
                base + "/swap-candidates?date=" + anchor.plusDays(4) + "&shiftId=open&kind=GIVE"));
        reads.add(new HttpRead(
                "roster-01-swap-candidates-swap-d+4",
                base + "/swap-candidates?date=" + anchor.plusDays(4) + "&shiftId=open&kind=SWAP"));
        reads.add(new HttpRead(
                "roster-01-swap-candidates-open-call-d+5",
                base + "/swap-candidates?date=" + anchor.plusDays(5) + "&shiftId=night&kind=OPEN_CALL"));
        for (int n = 1; n <= 4; n++) {
            reads.add(new HttpRead("roster-swap-0" + n, "/v1/roster-swaps/5e000000-0000-4000-8000-00000000000" + n));
        }
        for (int n = 1; n <= 2; n++) {
            reads.add(new HttpRead("roster-ask-0" + n, "/v1/roster-asks/a5000000-0000-4000-8000-00000000000" + n));
        }
        // ---- 제안·보관함·연동·차단(GET)
        reads.add(new HttpRead("schedule-proposals", "/v1/schedule-proposals"));
        reads.add(new HttpRead("schedule-proposals-accepted", "/v1/schedule-proposals?status=ACCEPTED"));
        reads.add(new HttpRead("schedule-interpretations-held", "/v1/schedule-interpretations/held"));
        reads.add(new HttpRead("team-01-integrations", "/v1/teams/" + CAFE + "/integrations"));
        reads.add(new HttpRead("me-blocks", "/v1/me/blocks"));
        reads.add(new HttpRead("me-blocks-preview-outsider", "/v1/me/blocks/preview?userId=" + user(7)));
        // ---- 읽기만 하는 POST
        reads.add(HttpRead.post(
                "me-schedule-conflicts-d+1",
                "/v1/me/schedule-conflicts",
                "{\"startAt\":\"" + moment(anchor.plusDays(1), 6) + "\",\"endAt\":\"" + moment(anchor.plusDays(1), 23)
                        + "\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"recurrence\":\"NONE\"}"));
        reads.add(HttpRead.post(
                "me-schedule-conflicts-weekly-d+4",
                "/v1/me/schedule-conflicts",
                "{\"startAt\":\"" + moment(anchor.plusDays(4), 7) + "\",\"endAt\":\"" + moment(anchor.plusDays(4), 15)
                        + "\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"recurrence\":\"WEEKLY\","
                        + "\"recurrenceEndAt\":\"" + moment(anchor.plusDays(30), 0) + "\",\"excludeScheduleId\":\""
                        + schedule(507) + "\"}"));
        List<String> scheduleIds =
                fixtureIds.stream().filter(id -> id.startsWith("5c")).toList();
        reads.add(HttpRead.post(
                "schedules-lookup-all",
                "/v1/schedules/lookup",
                "{\"ids\":["
                        + String.join(
                                ",",
                                scheduleIds.stream().map(id -> "\"" + id + "\"").toList()) + "]}"));
        reads.add(HttpRead.post(
                "schedule-109-series-edit-preview-no-repeat",
                "/v1/schedules/" + schedule(109) + "/series-edit-preview",
                "{\"recurrence\":\"NONE\"}"));
        reads.add(HttpRead.post(
                "team-invite-resolve-cafe-token", "/v1/team-invites/resolve", "{\"token\":\"fx-token-1\"}"));
        reads.add(
                HttpRead.post("team-invite-resolve-revoked", "/v1/team-invites/resolve", "{\"token\":\"fx-token-5\"}"));
        reads.add(HttpRead.post("share-link-resolve-01", "/v1/share-links/resolve", "{\"token\":\"fx-share-1\"}"));
        reads.add(HttpRead.post("share-link-resolve-revoked", "/v1/share-links/resolve", "{\"token\":\"fx-share-2\"}"));
        return List.copyOf(reads);
    }

    /** Omni 읽기 도구. 실제 모델을 부르지 않는다 — 도구 관문으로 바로 부른다. */
    static List<ToolRead> omni(LocalDate anchor) {
        String from = anchor.minusDays(31).toString();
        String to = anchor.plusDays(46).toString();
        Map<String, Ref> none = Map.of();
        Map<String, Ref> cafe = Map.of("team", new Ref(AssistantKinds.TEAM, CAFE));
        Map<String, Ref> published = Map.of("roster", new Ref(AssistantKinds.ROSTER, PUBLISHED));
        List<ToolRead> reads = new ArrayList<>();
        // ---- 일정 에이전트
        reads.add(new ToolRead(
                "list_schedules",
                AssistantAgents.SCHEDULE,
                "list_schedules",
                "{\"from\":\"" + from + "\",\"to\":\"" + anchor.plusDays(60) + "\"}",
                none));
        reads.add(new ToolRead(
                "list_schedules-query-shift",
                AssistantAgents.SCHEDULE,
                "list_schedules",
                "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"query\":\"근무\"}",
                none));
        reads.add(
                new ToolRead("list_deleted_schedules", AssistantAgents.SCHEDULE, "list_deleted_schedules", "{}", none));
        reads.add(new ToolRead(
                "search_schedules-cafe", AssistantAgents.SCHEDULE, "search_schedules", "{\"query\":\"카페\"}", none));
        reads.add(new ToolRead("get_settings", AssistantAgents.SCHEDULE, "get_settings", "{}", none));
        for (int n :
                List.of(101, 103, 104, 106, 107, 108, 109, 113, 114, 115, 116, 201, 203, 401, 402, 501, 504, 508)) {
            Map<String, Ref> one = Map.of("schedule", new Ref(AssistantKinds.SCHEDULE, schedule(n)));
            reads.add(new ToolRead(
                    "get_schedule-" + n,
                    AssistantAgents.SCHEDULE,
                    "get_schedule",
                    "{\"schedule\":\"@schedule\"}",
                    one));
        }
        for (int n : List.of(113, 114, 401, 508)) {
            Map<String, Ref> one = Map.of("schedule", new Ref(AssistantKinds.SCHEDULE, schedule(n)));
            reads.add(new ToolRead(
                    "get_edit_history-" + n,
                    AssistantAgents.SCHEDULE,
                    "get_edit_history",
                    "{\"schedule\":\"@schedule\"}",
                    one));
        }
        reads.add(new ToolRead(
                "list_sharing-113",
                AssistantAgents.SCHEDULE,
                "list_sharing",
                "{\"schedule\":\"@schedule\"}",
                Map.of("schedule", new Ref(AssistantKinds.SCHEDULE, schedule(113)))));
        // ---- 모임 에이전트
        reads.add(new ToolRead("list_teams", AssistantAgents.TEAM, "list_teams", "{}", none));
        reads.add(new ToolRead("list_open_invites", AssistantAgents.TEAM, "list_open_invites", "{}", none));
        reads.add(new ToolRead(
                "list_team_members-cafe", AssistantAgents.TEAM, "list_team_members", "{\"team\":\"@team\"}", cafe));
        reads.add(new ToolRead(
                "list_team_schedules-cafe", AssistantAgents.TEAM, "list_team_schedules", "{\"team\":\"@team\"}", cafe));
        reads.add(new ToolRead(
                "list_team_schedules-cafe-past",
                AssistantAgents.TEAM,
                "list_team_schedules",
                "{\"team\":\"@team\",\"past\":true}",
                cafe));
        reads.add(new ToolRead(
                "list_time_polls-cafe", AssistantAgents.TEAM, "list_time_polls", "{\"team\":\"@team\"}", cafe));
        reads.add(new ToolRead(
                "list_join_requests-cafe", AssistantAgents.TEAM, "list_join_requests", "{\"team\":\"@team\"}", cafe));
        reads.add(new ToolRead(
                "get_time_poll-02",
                AssistantAgents.TEAM,
                "get_time_poll",
                "{\"poll\":\"@poll\"}",
                Map.of("poll", new Ref(AssistantKinds.POLL, poll(2)))));
        reads.add(new ToolRead(
                "get_team_responses-402",
                AssistantAgents.TEAM,
                "get_team_responses",
                "{\"schedule\":\"@schedule\"}",
                Map.of("schedule", new Ref(AssistantKinds.SCHEDULE, schedule(402)))));
        // ---- 근무 에이전트(근무표·개인 근무)
        reads.add(new ToolRead("list_rosters", AssistantAgents.ROSTER, "list_rosters", "{}", none));
        reads.add(new ToolRead(
                "list_my_shifts",
                AssistantAgents.ROSTER,
                "list_my_shifts",
                "{\"from\":\"" + anchor.minusDays(7) + "\",\"to\":\"" + anchor.plusDays(7) + "\"}",
                none));
        for (int day : List.of(-3, 1, 5)) {
            reads.add(new ToolRead(
                    "get_roster_day-" + signed(day),
                    AssistantAgents.ROSTER,
                    "get_roster_day",
                    "{\"date\":\"" + anchor.plusDays(day) + "\",\"roster\":\"@roster\"}",
                    published));
        }
        reads.add(new ToolRead(
                "get_roster_status",
                AssistantAgents.ROSTER,
                "get_roster_status",
                "{\"roster\":\"@roster\"}",
                published));
        reads.add(new ToolRead(
                "get_roster_requests",
                AssistantAgents.ROSTER,
                "get_roster_requests",
                "{\"roster\":\"@roster\"}",
                Map.of("roster", new Ref(AssistantKinds.ROSTER, REQUESTING))));
        reads.add(new ToolRead("list_my_roster_swaps", AssistantAgents.ROSTER, "list_my_roster_swaps", "{}", none));
        reads.add(new ToolRead(
                "list_roster_swap_approvals", AssistantAgents.ROSTER, "list_roster_swap_approvals", "{}", none));
        reads.add(new ToolRead(
                "list_swap_candidates-d+4",
                AssistantAgents.ROSTER,
                "list_swap_candidates",
                "{\"date\":\"" + anchor.plusDays(4) + "\",\"shift\":\"오픈\",\"roster\":\"@roster\"}",
                published));
        reads.add(new ToolRead(
                "list_roster_candidates-d+6",
                AssistantAgents.ROSTER,
                "list_roster_candidates",
                "{\"date\":\"" + anchor.plusDays(6) + "\",\"shift\":\"마감\",\"roster\":\"@roster\"}",
                published));
        reads.add(new ToolRead("list_shift_types", AssistantAgents.ROSTER, "list_shift_types", "{}", none));
        reads.add(new ToolRead("get_shift_totals", AssistantAgents.ROSTER, "get_shift_totals", "{}", none));
        reads.add(new ToolRead(
                "get_shift_totals-span",
                AssistantAgents.ROSTER,
                "get_shift_totals",
                "{\"from\":\"" + anchor.minusDays(10) + "\",\"to\":\"" + anchor.plusDays(10) + "\"}",
                none));
        return List.copyOf(reads);
    }

    static String user(int n) {
        return "a1000000-0000-4000-8000-0000000000" + two(n);
    }

    static String team(int n) {
        return "7e000000-0000-4000-8000-0000000000" + two(n);
    }

    static String roster(int n) {
        return "0f000000-0000-4000-8000-0000000000" + two(n);
    }

    static String poll(int n) {
        return "9a000000-0000-4000-8000-0000000000" + two(n);
    }

    static String schedule(int n) {
        return "5c000000-0000-4000-8000-000000000" + n;
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : Integer.toString(n);
    }

    private static String signed(int day) {
        return day < 0 ? "d" + day : "d+" + day;
    }

    /** 서울 그날 {@code hour}시를 UTC 순간으로. */
    private static String moment(LocalDate day, int hour) {
        return day.atTime(hour, 0).atZone(SEOUL).toInstant().toString();
    }

    /** 서울 그날 0시를 UTC 순간으로 — 질의 문자열에 {@code +}를 넣지 않으려고. */
    private static String instant(LocalDate day) {
        return day.atStartOfDay(SEOUL).toInstant().toString();
    }
}
