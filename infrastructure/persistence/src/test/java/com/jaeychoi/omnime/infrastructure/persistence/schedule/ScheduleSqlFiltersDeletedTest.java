package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * 지운 일정이 새지 않게 — 손으로 쓴 SQL이 {@code schedules}를 읽거나 고치면 그 문장에 {@code deleted_at}이 있어야 한다. 엔티티와
 * JPQL은 {@code @SQLRestriction}이 거르지만 JDBC·native 문장은 스스로 걸러야 하고, 하나만 빠져도 공유받은 사람·모임 화면·위젯에
 * 지운 일정이 보인다.
 *
 * <p>모든 모듈의 {@code src/main/java}를 훑는다. 문장의 경계는 자바 문장({@code ;})이다 — 상수로 나눈 SQL은 그 상수의 문장에 조건을
 * 둔다. 일부러 지운 일정까지 보는 문장은 아래 {@link #ALLOWED}에 까닭과 함께 적는다. 적어 둔 것이 더는 없으면 그것도 실패다.
 */
class ScheduleSqlFiltersDeletedTest {

    /** 표를 읽거나 고치는 자리와, 있으면 그 별칭. */
    private static final Pattern TOUCHES_SCHEDULES =
            Pattern.compile("(?i)\\b(?:from|join|update)\\s+schedules\\b(?:\\s+(?:as\\s+)?([a-z_][a-z0-9_]*))?");

    /** 별칭 자리에 올 수 있는 SQL 낱말 — 별칭이 아니다. */
    private static final Set<String> KEYWORDS = Set.of(
            "where",
            "on",
            "join",
            "left",
            "right",
            "inner",
            "full",
            "cross",
            "set",
            "for",
            "order",
            "group",
            "limit",
            "union",
            "using",
            "returning",
            "having",
            "offset",
            "window",
            "natural",
            "and",
            "or");

    /** 별칭 없이 쓴 칸 — 다른 표의 {@code x.deleted_at}(탈퇴한 사람의 {@code users.deleted_at} 등)은 아니다. */
    private static final Pattern BARE_DELETED_AT = Pattern.compile("(?<![\\w.])deleted_at\\b");

    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

    /** 일부러 지운 일정까지 보는 문장. {@code (파일 이름, 문장에 든 글 — 딸린 표 검사에서는 표 이름, 까닭)}. */
    private static final List<Allowed> ALLOWED = List.of(
            new Allowed(
                    "ScheduleShiftSidesImpl.java",
                    "SELECT s.id FROM schedules s JOIN schedule_categories c ON c.id = s.category_id",
                    "근무 종류 판정: 지운 일정도 종류는 그대로다 — 지운 일정을 근무 아님으로 보고 근무 줄을 지우지 않게"),
            new Allowed(
                    "JdbcScheduleMembers.java",
                    "SELECT s.id FROM schedules s",
                    "Omni 오염 표시: 지운 일정 목록도 남이 쓴 글이 섞였는지 같은 물음을 한다 — 받은 id만 본다"),
            new Allowed("CheckPeriodsSql.java", "schedule_member_periods SET ended_at", "탈퇴는 지운 일정의 체크 기간도 닫는다"),
            new Allowed(
                    "JdbcBlockPairQueries.java",
                    "UPDATE team_schedule_requests r SET status = 'CANCELED'",
                    "차단은 지운 일정의 기다리는 요청도 닫는다 — 되살려도 돌아오지 않게"),
            new Allowed("JdbcMySharing.java", "DELETE FROM schedule_members", "탈퇴·차단 정리는 지운 일정의 공유까지 지운다"),
            new Allowed(
                    "JdbcActivationRepository.java",
                    "FROM schedules s WHERE s.user_id = c.id",
                    "관리자 지표: 손으로 등록한 적이 있나(만든 일) — 지워도 등록한 것이다"),
            new Allowed(
                    "JdbcActivityTimelineRepository.java",
                    "FROM schedules s WHERE s.user_id = :userId AND NOT EXISTS (SELECT 1 FROM schedule_origins",
                    "관리자 지표: 사람의 등록 기록(만든 때)"),
            new Allowed("JdbcFeatureUsageRepository.java", "COURSE_STOPS_SAVED", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed("JdbcFeatureUsageRepository.java", "CHALLENGE_CHECKS", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed(
                    "JdbcRegistrationMetricsRepository.java",
                    "count(*) AS events FROM schedules s",
                    "관리자 지표: 기간 안에 손으로 등록한 수(만든 일)"),
            new Allowed(
                    "JdbcAdminReportRepository.java",
                    "title_enc, location_enc, description_enc FROM schedules",
                    "신고 원문(운영자): 신고된 일정을 주인이 지웠어도 증거로 보인다(targetDeleted로 알린다)"),
            new Allowed(
                    "ProposalSql.java", "SELECT s.user_id, s.created_at AS at FROM schedules s", "관리자 지표: 등록 한 건마다"),
            new Allowed(
                    "JpaScheduleSteps.java",
                    "AS start_day FROM schedules",
                    "하위 작업 체크의 날(반복 없는 일정의 시작 날) — 하위 작업을 일정 id로 짚는 읽기라 지운 일정(지운 목록·되돌리기)도 같다"),
            new Allowed(
                    "JpaScheduleSteps.java",
                    "SELECT (start_at AT TIME ZONE timezone)::date FROM schedules",
                    "하위 작업 체크의 날(반복 일정의 시작 날) — 하위 작업을 일정 id로 짚는다"),
            new Allowed(
                    "JpaScheduleCategoryRepository.java",
                    "UPDATE schedules SET category_id = NULL WHERE category_id = :category",
                    "종류 지우기: 지운 일정의 종류도 비운다(외래 키가 SET NULL이 아니다 — 재설계 E 7절)"),
            new Allowed(
                    "InterpretationTargetJpaRepository.java",
                    "SELECT :interpretationId, s.id, :position FROM schedules s",
                    "바로 지운 취소의 대상 링크 — 대상은 방금 지움 표시한 일정이다"));

    @Test
    void everyHandWrittenScheduleStatementFiltersDeletedRows() throws IOException {
        List<String> missing = new ArrayList<>();
        Set<Allowed> used = new HashSet<>();
        for (Source source : sources()) {
            Matcher matcher = TOUCHES_SCHEDULES.matcher(source.code());
            while (matcher.find()) {
                String statement = statementAround(source.code(), matcher.start());
                if (filtersDeleted(statement)) {
                    continue;
                }
                List<Allowed> allowed = ALLOWED.stream()
                        .filter(entry -> entry.file().equals(source.name()) && statement.contains(entry.snippet()))
                        .toList();
                if (allowed.isEmpty()) {
                    missing.add(source.name() + ": " + firstLine(source.code(), matcher.start()));
                }
                used.addAll(allowed);
            }
        }

        assertThat(missing)
                .as("schedules를 읽는 SQL에 deleted_at 조건이 없다. 지운 일정까지 봐야 하면 ALLOWED에 까닭과 함께 적는다")
                .isEmpty();
        assertThat(ALLOWED.stream().filter(entry -> !used.contains(entry)).toList())
                .as("ALLOWED에 적었는데 그런 문장이 더는 없다 — 지운다")
                .isEmpty();
    }

    /** 일정에 딸린 표(와 그 엔티티). 지우기가 지움 표시라 줄이 남는다 — 일정 없이 읽으면 지운 일정이 새어 나간다. */
    private static final Pattern READS_CHILD_TABLE = Pattern.compile("(?i)(?<!delete )\\b(?:from|join)\\s+("
            + "schedule_reminders|schedule_members|schedule_member_reminders|schedule_checks"
            + "|schedule_member_periods|schedule_member_skips|schedule_share_links|team_schedule_requests"
            + "|team_schedule_dismissals|team_time_polls|team_time_poll_[a-z_]+|schedule_steps"
            + "|schedule_step_checks|schedule_course_stops|schedule_occurrence_overrides|schedule_edit_history"
            + "|interpretation_targets|interpretation_target_candidates|calendar_event_links"
            + "|schedule_match_embeddings|reports|ai_pending_actions|schedule_shifts"
            // 재설계의 곁 표(PR-C·D·E) — 성격·소속·출처 곁 줄도 지움 표시된 일정의 것이 남는다.
            + "|schedule_origins|schedule_anniversaries|team_schedules|team_schedule_invites"
            + "|ScheduleReminderEntity|ScheduleCheckLinkEntity|CourseStopEntity|ScheduleStepEntity"
            + "|ScheduleOriginLinkEntity|ScheduleAnniversaryLinkEntity|TeamScheduleLinkEntity|RosterCellLinkEntity"
            + "|ScheduleStepCheckEntity|ScheduleOccurrenceOverrideEntity|InterpretationTargetEntity"
            + "|InterpretationTargetCandidateEntity)\\b");

    /**
     * 일정 하나(들)를 가리켜 읽는다 — 부르는 쪽이 지운 일정을 거르는 일정 읽기로 그 id를 얻었거나, 거르는 일정 질의의 하위 조회다(바깥 일정의
     * 별칭 {@code s}·{@code schedules}, 별칭을 받는 조각의 {@code " + schedule + ".id}).
     */
    private static final Pattern KEYED_BY_SCHEDULE = Pattern.compile("(?i)(schedule_?id\\s*(=|in)\\s*\\(?\\s*[:?]"
            + "|schedule_?id\\s*=\\s*(s|schedules)\\.id|schedule_?id\\s*=\\s*\"\\s*\\+\\s*\\w+\\s*\\+\\s*\"\\.id)");

    /**
     * 딸린 표를 일정 id 없이 읽는 파일과 그 표, 까닭. 새 파일이 딸린 표를 사람·토큰·전체로 읽으면 일정과 이어 지운 일정을 거르거나
     * 여기에 까닭을 적는다.
     */
    private static final List<Allowed> CHILD_ALLOWED = List.of(
            new Allowed(
                    "ScheduleDeletionSql.java",
                    "calendar_event_links",
                    "기기 동기화 되살리기: 되살릴 지운 일정을 짝으로 고른다 — 쓰는 두 문장이 deleted_at IS NOT NULL을 함께 건다"),
            new Allowed(
                    "JpaScheduleCategoryRepository.java",
                    "schedule_shifts",
                    "종류를 지울 때 떼어 낸 시간대를 지운 일정을 포함해 아무 근무도 가리키지 않을 때만 지운다"),
            new Allowed(
                    "JdbcWithdrawnUserPurger.java",
                    "schedule_shifts",
                    "탈퇴 파기: 지운 일정을 포함해 아무 근무도 가리키지 않는 떼어 둔 시간대만 지운다"),
            new Allowed(
                    "JdbcOpsQueueReadings.java",
                    "ai_pending_actions",
                    "운영 상태판 스냅샷: 기다리는·실행 중인 카드 수와 가장 오래된 때만 센다 — 일정 내용을 읽지 않는다"),
            new Allowed("JdbcAdminReportRepository.java", "team_time_polls", "신고된 투표 원문(관리자)"),
            new Allowed("JdbcAdminUserDirectoryRepository.java", "calendar_event_links", "연결한 캘린더 제공자 이름(관리자)"),
            new Allowed("JdbcFeatureUsageRepository.java", "schedule_share_links", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed("JdbcFeatureUsageRepository.java", "schedule_members", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed("JdbcFeatureUsageRepository.java", "calendar_event_links", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed("JdbcFeatureUsageRepository.java", "schedule_course_stops", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed(
                    "JpaCalendarConnectionAccountRepository.java",
                    "calendar_event_links",
                    "연결의 건너뛴 이벤트(일정 없는 줄)와 연결 정리"),
            new Allowed(
                    "JdbcCalendarEventLinkRepository.java",
                    "calendar_event_links",
                    "서버가 읽는 캘린더의 대응표 — 지운 일정을 가리키면 따라가기가 빈 값을 받아 다시 가져오기(되살리기)로 간다"),
            new Allowed("JdbcBlockPairQueries.java", "team_time_polls", "차단 정리: 정하기 전 투표"),
            new Allowed("JdbcMySharing.java", "schedule_members", "탈퇴·차단 정리는 지운 일정의 공유까지 지운다"),
            new Allowed("JdbcShareLinks.java", "schedule_members", "링크로 들어온 수 — 링크 id로 센다"),
            new Allowed(
                    "JdbcShareLinks.java",
                    "schedule_share_links",
                    "토큰·만든 사람으로 찾은 링크는 받기·미리보기가 일정을 잠그거나 읽어(지운 일정 제외) 없는 링크로 답한다"),
            new Allowed(
                    "JdbcTimePolls.java",
                    "team_time_polls",
                    "정한 투표만 일정을 가리킨다 — id로 읽는 자리는 NOT_DECIDED_INTO_DELETED가, 목록은 정하기 전 투표만 싣는다"),
            new Allowed("JdbcBlockPairQueries.java", "team_time_poll_members", "차단 정리: 정하기 전 투표의 사람"),
            new Allowed(
                    "JdbcTimePolls.java",
                    "team_time_poll_members",
                    "투표의 표 — 정한 투표만 일정을 가리키고, 그 투표는 id로 읽을 때 NOT_DECIDED_INTO_DELETED가 거른다"),
            new Allowed(
                    "JdbcTimePolls.java",
                    "team_time_poll_cells",
                    "투표의 표 — 정한 투표만 일정을 가리키고, 그 투표는 id로 읽을 때 NOT_DECIDED_INTO_DELETED가 거른다"),
            new Allowed(
                    "JdbcTimePolls.java",
                    "team_time_poll_dates",
                    "투표의 표 — 정한 투표만 일정을 가리키고, 그 투표는 id로 읽을 때 NOT_DECIDED_INTO_DELETED가 거른다"),
            new Allowed(
                    "JdbcTimePolls.java",
                    "team_time_poll_reminders",
                    "투표의 표 — 정한 투표만 일정을 가리키고, 그 투표는 id로 읽을 때 NOT_DECIDED_INTO_DELETED가 거른다"),
            new Allowed("JdbcTeamMetrics.java", "reports", "신고(운영자) — 신고는 증거라 대상 일정을 지웠어도 센다"),
            new Allowed("JdbcAdminTeamRepository.java", "reports", "신고(운영자) — 신고는 증거라 대상 일정을 지웠어도 센다"),
            new Allowed("JdbcAdminReportRepository.java", "reports", "신고(운영자) — 신고는 증거라 대상 일정을 지웠어도 센다"),
            new Allowed("JdbcUserModerationCounts.java", "reports", "신고(운영자) — 신고는 증거라 대상 일정을 지웠어도 센다"),
            new Allowed("JdbcReports.java", "reports", "사람이 낸 신고 줄(쓰기·중복 확인) — 일정 내용을 싣지 않는다"),
            new Allowed("JdbcCaseRecipients.java", "reports", "신고 운영 — 신고는 증거라 대상 일정을 지웠어도 신고한 사람에게 답한다"),
            new Allowed("JdbcSupportCases.java", "reports", "신고 운영 — 콘솔에서 처리한 신고의 건을 닫는다(일정 내용을 읽지 않는다)"),
            new Allowed("JdbcCaseDetails.java", "reports", "신고 운영 — 운영 채널에 사유별 수만 보인다(일정 내용을 읽지 않는다)"),
            new Allowed("JdbcAdminSupportCases.java", "reports", "신고 운영(콘솔) — 신고의 대상으로 운영 건을 찾는다(일정 내용을 읽지 않는다)"),
            new Allowed("JdbcInbox.java", "reports", "처리함(콘솔) — 신고 건의 대상에 처리 대기인 신고 수만 센다(일정 내용을 읽지 않는다)"),
            new Allowed(
                    "JdbcReportInbox.java",
                    "reports",
                    "내 신고(신고한 사람) — 대상 종류만 읽고 일정 id·내용은 읽지 않는다. 대상을 지웠어도 내가 한 신고와 받은 답은 보인다"));

    @Test
    void everyChildTableReadIsKeyedByAScheduleOrFiltersDeletedRows() throws IOException {
        List<String> missing = new ArrayList<>();
        Set<Allowed> used = new HashSet<>();
        for (Source source : sources()) {
            Matcher matcher = READS_CHILD_TABLE.matcher(source.code());
            while (matcher.find()) {
                String statement = statementAround(source.code(), matcher.start());
                if (KEYED_BY_SCHEDULE.matcher(statement).find() || filtersDeleted(statement)) {
                    continue;
                }
                String table = matcher.group(1).toLowerCase(Locale.ROOT);
                List<Allowed> allowed = CHILD_ALLOWED.stream()
                        .filter(entry -> entry.file().equals(source.name())
                                && entry.snippet().toLowerCase(Locale.ROOT).equals(table))
                        .toList();
                if (allowed.isEmpty()) {
                    missing.add(source.name() + " (" + table + "): " + firstLine(source.code(), matcher.start()));
                }
                used.addAll(allowed);
            }
        }

        assertThat(missing)
                .as("딸린 표를 일정 id 없이 읽는데 지운 일정을 거르지 않는다. 일정과 이어 그 별칭의 deleted_at을 보거나 CHILD_ALLOWED에 까닭을 적는다")
                .isEmpty();
        assertThat(CHILD_ALLOWED.stream().filter(entry -> !used.contains(entry)).toList())
                .as("CHILD_ALLOWED에 적었는데 그런 읽기가 더는 없다 — 지운다")
                .isEmpty();
    }

    /**
     * 문장 안의 {@code schedules} 자리마다 그 별칭의 {@code deleted_at}이 있다 — 별칭마다 자리 수만큼. 별칭 없는 자리는 별칭 없는
     * (또는 {@code schedules.}로 적은) {@code deleted_at}을 센다. 한 자리만 걸러도 통과하던 틈(같은 문장의 다른 {@code schedules s2})과
     * 다른 표의 {@code u.deleted_at}으로 통과하던 틈을 막는다. {@code schedules}가 없는 문장은 거르지 않는 것이다.
     */
    private static boolean filtersDeleted(String statement) {
        Map<String, Integer> places = new HashMap<>();
        Matcher matcher = TOUCHES_SCHEDULES.matcher(statement);
        while (matcher.find()) {
            String alias = matcher.group(1);
            String key = alias == null || KEYWORDS.contains(alias.toLowerCase(Locale.ROOT)) ? "" : alias;
            places.merge(key, 1, Integer::sum);
        }
        if (places.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, Integer> place : places.entrySet()) {
            Pattern filter = place.getKey().isEmpty()
                    ? BARE_DELETED_AT
                    : Pattern.compile("\\b" + Pattern.quote(place.getKey()) + "\\.deleted_at\\b");
            if (count(filter, statement) < place.getValue()) {
                return false;
            }
        }
        return true;
    }

    private static int count(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        return found;
    }

    /** 훑을 글 — 모든 모듈의 {@code src/main/java}와, 마이그레이션 밖의 {@code src/main/resources} SQL 파일. */
    private static List<Source> sources() throws IOException {
        Path root = repositoryRoot();
        List<Path> paths;
        try (Stream<Path> files = Files.walk(root)) {
            paths = files.filter(path -> !path.toString().contains("/build/"))
                    .filter(path -> (path.toString().endsWith(".java")
                                    && path.toString().contains("/src/main/java/"))
                            || (path.toString().endsWith(".sql")
                                    && path.toString().contains("/src/main/resources/")
                                    && !path.toString().contains("/db/migration/")))
                    .toList();
        }
        List<Source> sources = new ArrayList<>();
        for (Path path : paths) {
            sources.add(new Source(path.getFileName().toString(), normalized(Files.readString(path))));
        }
        return sources;
    }

    /** 주석을 지우고, 이어 붙인 글자({@code "FROM " + "schedules"})를 한 덩어리로 잇는다. */
    private static String normalized(String code) {
        return CONCATENATION.matcher(withoutComments(code)).replaceAll("");
    }

    private static final Pattern CONCATENATION = Pattern.compile("\"\\s*\\+\\s*\"");

    private record Source(String name, String code) {}

    private static Path repositoryRoot() {
        Path here = Path.of("").toAbsolutePath();
        while (here != null && !Files.exists(here.resolve("settings.gradle"))) {
            here = here.getParent();
        }
        if (here == null) {
            throw new UncheckedIOException(new IOException("could not find the repository root"));
        }
        return here;
    }

    private static String withoutComments(String code) {
        return LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(code).replaceAll("")).replaceAll("");
    }

    /** 그 자리를 품은 자바 문장 — 앞뒤의 {@code ;} 사이. SQL에는 {@code ;}를 쓰지 않는다. */
    private static String statementAround(String code, int at) {
        int start = code.lastIndexOf(';', at) + 1;
        int end = code.indexOf(';', at);
        return code.substring(start, end < 0 ? code.length() : end);
    }

    private static String firstLine(String code, int at) {
        int start = code.lastIndexOf('\n', at) + 1;
        int end = code.indexOf('\n', at);
        return code.substring(start, end < 0 ? code.length() : end).strip();
    }

    private record Allowed(String file, String snippet, String reason) {}
}
