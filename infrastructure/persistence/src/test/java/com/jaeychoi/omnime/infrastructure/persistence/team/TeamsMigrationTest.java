package com.jaeychoi.omnime.infrastructure.persistence.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-D 마이그레이션(L1, {@code V20261101_2300}). 빈 DB를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올려 운영 모양 고정 데이터를 넣고(연습 수
 * 세기 "전"은 여기서), PR-C까지 올린 뒤 옛 모양(일정의 모임 칸 일곱·deleted_team_id, teams.purge_at, 근무표 멤버의 left_at·left_reason)을 줄 단위로
 * 읽어 두고 끝까지 올려 견준다.
 *
 * <ul>
 *   <li>모임 상태 다섯(진행·끝남·삭제 대기·운영자 숨김·숨김 + 삭제 대기 정리 시각 지남)과 모임장 없는 숨긴 모임이 칸 그대로 남고 지움 표시가 없다.
 *       완전히 지운 모임(7e..06)은 묘비 줄 하나 — 이름·색·삭제 요청 시각 없음, 지운 때 = 그 모임 일정이 지워진 때
 *   <li>모임 일정마다(지운 일정·지운 모임 포함) 모임·성격·참여자 편집·누구에게(근무표 근무는 줄 없음)·넘긴 때(수정 기록 HANDED_OVER)·주인이 옛 칸과
 *       같다. 숨김은 모임 상태로 읽는다 — 옛 숨김 칸과 다른 줄은 삭제 대기 모임인데 숨김 칸이 비어 있던 북한산(5c..0421) 하나다(그 모임 상태대로 숨는다)
 *   <li>모임 멤버·투표 멤버·칸은 그대로(남은 줄), 근무표 멤버의 빠진 때·까닭은 옛 값과 같게 읽힌다(TEAM_LEFT는 모임 멤버 줄에서)
 *   <li>옛 칸·트리거가 없고, 모임을 가리키는 외래 키가 모두 RESTRICT, 사용자 id는 SET NULL(거절 기록만 CASCADE)
 *   <li>연습 수 세기(전후)가 맞고 점검 조회문(옮긴 뒤 판)이 0줄
 * </ul>
 */
@Testcontainers
class TeamsMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** PR-C 마이그레이션 — PR-D 바로 앞. */
    private static final String BEFORE_D = "20261101.2100";

    private static final String PURGED_TEAM = "7e000000-0000-4000-8000-000000000006";
    private static final String HIKING_SCHEDULE = "5c000000-0000-4000-8000-000000000421";

    private static JdbcTemplate jdbc;
    private static List<Map<String, Object>> teamsBefore;
    private static List<Map<String, Object>> teamSchedulesBefore;
    private static List<Map<String, Object>> membersBefore;
    private static List<Map<String, Object>> rosterMembersBefore;
    private static List<Map<String, Object>> pollMembersBefore;
    private static Map<String, Long> countsBefore;
    private static Map<String, String> rehearsalBefore;

    @BeforeAll
    static void migrateTheWorld() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
        migrate(MigrationVersion.fromVersion(ProdShapeWorld.SCHEMA_VERSION));
        try (Connection connection = connect()) {
            ProdShapeWorld.load(connection, ProdShapeWorld.today());
        }
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        rehearsalBefore = rehearsalCounts("counts.sql");

        migrate(MigrationVersion.fromVersion(BEFORE_D));
        teamsBefore = jdbc.queryForList(
                """
                SELECT id::text AS id, status, archived_at::text AS archived, delete_requested_at::text AS requested,
                       (delete_requested_at + interval '7 days')::text AS purge_from_request, purge_at::text AS purge,
                       moderated_hidden_at::text AS hidden, ends_at::text AS ends, end_policy, join_policy, visibility, color,
                       encode(name_enc, 'hex') AS name, encode(description_enc, 'hex') AS description, version
                  FROM teams ORDER BY id
                """);
        teamSchedulesBefore = jdbc.queryForList(
                """
                SELECT s.id::text AS id, COALESCE(s.team_id, s.deleted_team_id)::text AS team, s.team_category_type AS kind,
                       s.team_participants_can_edit AS can_edit, s.team_audience AS audience, s.team_apply_open AS apply_open,
                       s.team_handed_over_at::text AS handed_over, s.user_id::text AS owner, s.deleted_at IS NOT NULL AS deleted,
                       s.team_hidden_at IS NOT NULL AS hidden
                  FROM schedules s WHERE s.team_id IS NOT NULL OR s.deleted_team_id IS NOT NULL ORDER BY s.id
                """);
        membersBefore = jdbc.queryForList(
                """
                SELECT team_id::text AS team, user_id::text AS member, role, joined_at::text AS joined, joined_generation
                  FROM team_members ORDER BY team_id, user_id
                """);
        rosterMembersBefore = jdbc.queryForList(
                """
                SELECT roster_id::text AS roster, user_id::text AS member, left_at::text AS left_at, left_reason
                  FROM roster_members ORDER BY roster_id, user_id
                """);
        pollMembersBefore = jdbc.queryForList(
                """
                SELECT poll_id::text AS poll, user_id::text AS member, joined_via, answer, answered_at::text AS answered
                  FROM team_time_poll_members ORDER BY poll_id, user_id
                """);
        countsBefore = counts();

        migrate(MigrationVersion.LATEST);
    }

    @Test
    void everyTeamStaysAsItWasAndThePurgedTeamBecomesOneTombstone() {
        assertThat(teamsBefore).extracting(row -> row.get("status")).contains("ACTIVE", "ARCHIVED", "PENDING_DELETE");
        assertThat(teamsBefore)
                .anyMatch(row -> row.get("hidden") != null && "PENDING_DELETE".equals(row.get("status")));
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : teamsBefore) {
            Map<String, Object> after = jdbc.queryForMap(
                    """
                    SELECT status, archived_at::text AS archived, delete_requested_at::text AS requested,
                           moderated_hidden_at::text AS hidden, ends_at::text AS ends, end_policy, join_policy, visibility, color,
                           encode(name_enc, 'hex') AS name, encode(description_enc, 'hex') AS description, version,
                           deleted_at
                      FROM teams WHERE id = ?::uuid
                    """,
                    before.get("id"));
            boolean same = after.get("deleted_at") == null
                    && Objects.equals(before.get("purge"), before.get("purge_from_request"));
            for (String column : List.of(
                    "status",
                    "archived",
                    "requested",
                    "hidden",
                    "ends",
                    "end_policy",
                    "join_policy",
                    "visibility",
                    "color",
                    "name",
                    "description",
                    "version")) {
                same &= Objects.equals(before.get(column), after.get(column));
            }
            if (!same) {
                differ.add(before.get("id") + " " + before + " → " + after);
            }
        }
        assertThat(differ).isEmpty();

        Map<String, Object> tombstone = jdbc.queryForMap(
                """
                SELECT status, name_enc IS NULL AS nameless, description_enc IS NULL AS no_description, color, image_asset_id,
                       delete_requested_at, moderated_hidden_at,
                       deleted_at = (SELECT MIN(s.deleted_at) FROM schedules s JOIN team_schedules t ON t.schedule_id = s.id
                                      WHERE t.team_id = teams.id AND s.deleted_via = 'TEAM_DELETED') AS gone_with_its_schedules
                  FROM teams WHERE id = ?::uuid
                """,
                PURGED_TEAM);
        assertThat(tombstone)
                .containsEntry("status", "PENDING_DELETE")
                .containsEntry("nameless", true)
                .containsEntry("no_description", true)
                .containsEntry("color", null)
                .containsEntry("image_asset_id", null)
                .containsEntry("delete_requested_at", null)
                .containsEntry("moderated_hidden_at", null)
                .containsEntry("gone_with_its_schedules", true);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teams", Long.class))
                .isEqualTo(teamsBefore.size() + 1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teams WHERE deleted_at IS NOT NULL", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void everyTeamScheduleReadsTheTeamFieldsItHadIncludingDeletedOnes() {
        assertThat(teamSchedulesBefore).hasSizeGreaterThanOrEqualTo(20);
        assertThat(teamSchedulesBefore).anyMatch(row -> row.get("handed_over") != null);
        assertThat(teamSchedulesBefore).anyMatch(row -> Boolean.TRUE.equals(row.get("deleted")));
        assertThat(teamSchedulesBefore).anyMatch(row -> "SHIFT".equals(row.get("kind")));
        assertThat(teamSchedulesBefore).anyMatch(row -> PURGED_TEAM.equals(row.get("team")));
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : teamSchedulesBefore) {
            Map<String, Object> after = jdbc.queryForMap(
                    """
                    SELECT t.team_id::text AS team, t.kind, t.participants_can_edit AS can_edit, i.scope,
                           (SELECT MAX(h.created_at)::text FROM schedule_edit_history h
                             WHERE h.schedule_id = s.id AND h.kind = 'HANDED_OVER') AS handed_over,
                           (SELECT COUNT(*) FROM schedule_edit_history h
                             WHERE h.schedule_id = s.id AND h.kind = 'HANDED_OVER' AND h.editor_id = s.user_id
                               AND h.changes_enc IS NULL) AS handover_rows,
                           s.user_id::text AS owner, s.deleted_at IS NOT NULL AS deleted,
                           (m.status = 'PENDING_DELETE' OR m.deleted_at IS NOT NULL OR m.moderated_hidden_at IS NOT NULL) AS hidden
                      FROM schedules s
                      JOIN team_schedules t ON t.schedule_id = s.id
                      JOIN teams m ON m.id = t.team_id
                      LEFT JOIN team_schedule_invites i ON i.schedule_id = s.id
                     WHERE s.id = ?::uuid
                    """,
                    before.get("id"));
            String scope = (String) after.get("scope");
            boolean shift = "SHIFT".equals(before.get("kind"));
            boolean same = Objects.equals(before.get("team"), after.get("team"))
                    && Objects.equals(before.get("kind"), after.get("kind"))
                    && Objects.equals(before.get("can_edit"), after.get("can_edit"))
                    && Objects.equals(before.get("handed_over"), after.get("handed_over"))
                    && ((Long) after.get("handover_rows")) == (before.get("handed_over") == null ? 0 : 1)
                    && Objects.equals(before.get("owner"), after.get("owner"))
                    && Objects.equals(before.get("deleted"), after.get("deleted"));
            if (shift) {
                same &= scope == null;
            } else {
                same &= Objects.equals(before.get("audience"), "ALL".equals(scope) ? "ALL" : "SELECTED")
                        && Objects.equals(before.get("apply_open"), !"SELECTED_CLOSED".equals(scope));
            }
            // 숨김은 이제 모임 상태다. 옛 칸이 모임 상태와 어긋난 줄(삭제 대기인데 숨김 칸이 빈 북한산)만 다르다 — 지운 모임은 일정이 이미 지움 표시다.
            boolean hiddenChanged = !Objects.equals(before.get("hidden"), after.get("hidden"));
            if (hiddenChanged && !HIKING_SCHEDULE.equals(before.get("id")) && !PURGED_TEAM.equals(before.get("team"))) {
                same = false;
            }
            if (!same) {
                differ.add(before.get("id") + " " + before + " → " + after);
            }
        }
        assertThat(differ).isEmpty();
        assertThat(teamSchedulesBefore)
                .filteredOn(row -> HIKING_SCHEDULE.equals(row.get("id")))
                .singleElement()
                .satisfies(row ->
                        assertThat(row.get("hidden")).as("옛 숨김 칸은 비어 있었다").isEqualTo(false));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM team_schedules", Long.class))
                .isEqualTo((long) teamSchedulesBefore.size());
    }

    @Test
    void membersPollMembersAndRosterMembersReadTheSame() {
        assertThat(
                        jdbc.queryForList(
                                """
                        SELECT team_id::text AS team, user_id::text AS member, role, joined_at::text AS joined, joined_generation
                          FROM team_members WHERE left_at IS NULL ORDER BY team_id, user_id
                        """))
                .isEqualTo(membersBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM team_members WHERE left_at IS NOT NULL", Long.class))
                .as("지금까지 진짜로 지운 멤버 줄은 되살릴 수 없다 — 옮긴 직후 떠난 줄은 없다")
                .isZero();
        assertThat(
                        jdbc.queryForList(
                                """
                        SELECT poll_id::text AS poll, user_id::text AS member, joined_via, answer, answered_at::text AS answered
                          FROM team_time_poll_members WHERE left_at IS NULL ORDER BY poll_id, user_id
                        """))
                .isEqualTo(pollMembersBefore);

        assertThat(rosterMembersBefore)
                .extracting(row -> row.get("left_reason"))
                .contains("TEAM_LEFT", "REMOVED");
        List<Map<String, Object>> rosterMembersAfter = jdbc.queryForList(
                """
                SELECT m.roster_id::text AS roster, ma.user_id::text AS member, m.removed_at::text AS left_at,
                       CASE WHEN m.removed_at IS NULL THEN NULL
                            WHEN EXISTS (SELECT 1 FROM team_members tm
                                          WHERE tm.team_id = r.team_id AND tm.user_id = ma.user_id AND tm.left_at IS NULL
                                            AND tm.joined_at <= m.removed_at) THEN 'REMOVED'
                            ELSE 'TEAM_LEFT' END AS left_reason
                  FROM roster_members m JOIN rosters r ON r.id = m.roster_id
                  JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                 ORDER BY m.roster_id, ma.user_id
                """);
        assertThat(rosterMembersAfter).isEqualTo(rosterMembersBefore);
    }

    @Test
    void otherTeamTablesKeepEveryRow() {
        Map<String, Long> after = counts();
        assertThat(after).isEqualTo(countsBefore);
    }

    @Test
    void theOldColumnsAreGoneAndTeamForeignKeysNoLongerCascade() {
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM information_schema.columns
                         WHERE (table_name = 'schedules' AND column_name IN ('team_id', 'team_audience', 'team_apply_open',
                                'team_hidden_at', 'team_category_type', 'team_handed_over_at', 'team_participants_can_edit',
                                'deleted_team_id'))
                            OR (table_name = 'teams' AND column_name = 'purge_at')
                            OR (table_name = 'roster_members' AND column_name IN ('left_at', 'left_reason'))
                        """,
                        Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM pg_trigger WHERE tgname = 'mark_team_schedules_deleted'", Long.class))
                .isZero();
        assertThat(jdbc.queryForList(
                        """
                        SELECT conrelid::regclass::text || ' ' || confdeltype::text FROM pg_constraint
                         WHERE contype = 'f' AND confrelid = 'teams'::regclass ORDER BY 1
                        """,
                        String.class))
                .as("모임을 가리키는 외래 키는 모두 RESTRICT(r)")
                .allMatch(row -> row.endsWith(" r"))
                .hasSize(12);
        assertThat(jdbc.queryForList(
                        """
                        SELECT conrelid::regclass::text || '.' || a.attname || ' ' || c.confdeltype::text
                          FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
                         WHERE c.contype = 'f' AND c.confrelid = 'users'::regclass
                           AND conrelid::regclass::text IN ('team_invites', 'team_join_requests', 'team_schedule_requests',
                               'team_time_polls', 'rosters', 'roster_templates', 'team_invite_history', 'team_invite_denials')
                         ORDER BY 1
                        """,
                        String.class))
                .contains(
                        "team_invites.issued_by n",
                        "team_join_requests.decided_by n",
                        "team_schedule_requests.decided_by n",
                        "team_time_polls.created_by n",
                        "rosters.created_by n",
                        "roster_templates.created_by n",
                        "team_invite_history.issued_by n",
                        "team_invite_denials.user_id c");
    }

    @Test
    void theRehearsalCountsMatchBeforeAndAfter() {
        Map<String, String> after = rehearsalCounts("counts-after.sql");
        Map<String, String> matched = new LinkedHashMap<>();
        after.forEach((name, count) -> {
            if (name.endsWith(" (after)")) {
                String before = name.substring(0, name.length() - " (after)".length());
                assertThat(rehearsalBefore).as("counts.sql에 짝이 있다: " + before).containsKey(before);
                matched.put(before, count);
            }
        });
        assertThat(matched.keySet()).anyMatch(name -> name.startsWith("team members"));
        matched.forEach((name, count) -> assertThat(count).as(name).isEqualTo(rehearsalBefore.get(name)));
    }

    @Test
    void theInvariantChecksFindNothingAfterTheMigration() {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).isEmpty();
    }

    /** 옮기기 전후 그대로여야 하는 표의 줄 수. */
    private static Map<String, Long> counts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String table : List.of(
                "team_invites",
                "team_join_requests",
                "team_invite_denials",
                "team_time_polls",
                "team_time_poll_cells",
                "team_time_poll_dates",
                "team_schedule_requests",
                "team_schedule_dismissals",
                "schedule_members",
                "schedule_member_skips",
                "rosters",
                "roster_members",
                "roster_cells",
                "roster_draft_cells",
                "roster_templates",
                "interpretations",
                "integration_connections",
                "schedules",
                "schedule_shifts")) {
            counts.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class));
        }
        counts.put(
                "schedule_edit_history (not handed over)",
                jdbc.queryForObject(
                        // 재설계 E가 더하는 마지막 수정 표시(바뀐 칸 없는 EDITED)는 세지 않는다 — 이 시험은 끝까지 올린 뒤를 본다.
                        "SELECT COUNT(*) FROM schedule_edit_history WHERE kind IN ('CREATED', 'EDITED') AND changes_enc IS NOT NULL",
                        Long.class));
        return counts;
    }

    private static Map<String, String> rehearsalCounts(String file) {
        String script;
        try {
            script = java.nio.file.Files.readString(
                    java.nio.file.Path.of("../../scripts/prod-rehearsal", file), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("could not read " + file, e);
        }
        Map<String, String> counts = new LinkedHashMap<>();
        StringBuilder statement = new StringBuilder();
        for (String line : script.split("\n")) {
            if (line.strip().startsWith("--")) {
                continue;
            }
            statement.append(line).append('\n');
            if (line.strip().endsWith(";")) {
                String sql = statement.toString().strip();
                jdbc.query(sql.substring(0, sql.length() - 1), rs -> {
                    counts.put(rs.getString(2), rs.getString(3));
                });
                statement.setLength(0);
            }
        }
        return counts;
    }

    private static void migrate(MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
