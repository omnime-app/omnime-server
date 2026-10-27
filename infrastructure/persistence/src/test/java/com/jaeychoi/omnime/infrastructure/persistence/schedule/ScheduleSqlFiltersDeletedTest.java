package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

    /** 일부러 지운 일정까지 보는 문장. {@code (파일 이름, 문장에 든 글, 까닭)}. */
    private static final List<Allowed> ALLOWED = List.of(
            new Allowed(
                    "JdbcTeamScheduleRecords.java", "SET team_hidden_at = :at", "모임 숨김은 지운 일정에도 건다 — 숨은 동안 되살려도 숨은 채로"),
            new Allowed("JdbcTeamScheduleRecords.java", "SET team_hidden_at = NULL", "숨김 풀기도 같다"),
            new Allowed(
                    "JdbcTeamScheduleRecords.java",
                    "DELETE FROM schedules WHERE team_id",
                    "모임 완전 삭제는 진짜 삭제다(모임 행의 CASCADE와 같다)"),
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
                    "FROM schedules s WHERE s.user_id = :userId AND s.source = 'MANUAL'",
                    "관리자 지표: 사람의 등록 기록(만든 때)"),
            new Allowed("JdbcFeatureUsageRepository.java", "COURSE_STOPS_SAVED", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed("JdbcFeatureUsageRepository.java", "CHALLENGE_CHECKS", "관리자 지표: 기능을 쓴 횟수"),
            new Allowed(
                    "JdbcRegistrationMetricsRepository.java",
                    "count(*) AS events FROM schedules s",
                    "관리자 지표: 기간 안에 손으로 등록한 수(만든 일)"),
            new Allowed(
                    "ProposalSql.java", "SELECT s.user_id, s.created_at AS at FROM schedules s", "관리자 지표: 등록 한 건마다"));

    @Test
    void everyHandWrittenScheduleStatementFiltersDeletedRows() throws IOException {
        List<String> missing = new ArrayList<>();
        Set<Allowed> used = new HashSet<>();
        for (Path source : mainSources()) {
            String name = source.getFileName().toString();
            String code = withoutComments(Files.readString(source));
            Matcher matcher = TOUCHES_SCHEDULES.matcher(code);
            while (matcher.find()) {
                String statement = statementAround(code, matcher.start());
                if (filtersDeleted(statement, matcher.group(1))) {
                    continue;
                }
                List<Allowed> allowed = ALLOWED.stream()
                        .filter(entry -> entry.file().equals(name) && statement.contains(entry.snippet()))
                        .toList();
                if (allowed.isEmpty()) {
                    missing.add(name + ": " + firstLine(code, matcher.start()));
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

    /** 별칭이 있으면 그 별칭의 {@code deleted_at}이, 없으면 별칭 없는 {@code deleted_at}이 문장에 있다. */
    private static boolean filtersDeleted(String statement, String alias) {
        if (alias != null && !KEYWORDS.contains(alias.toLowerCase(java.util.Locale.ROOT))) {
            return Pattern.compile("\\b" + Pattern.quote(alias) + "\\.deleted_at\\b")
                    .matcher(statement)
                    .find();
        }
        return BARE_DELETED_AT.matcher(statement).find();
    }

    private static List<Path> mainSources() throws IOException {
        Path root = repositoryRoot();
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> path.toString().contains("/src/main/java/"))
                    .filter(path -> !path.toString().contains("/build/"))
                    .toList();
        }
    }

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
