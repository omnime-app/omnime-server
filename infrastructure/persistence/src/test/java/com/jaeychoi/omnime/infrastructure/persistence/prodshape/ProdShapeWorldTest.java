package com.jaeychoi.omnime.infrastructure.persistence.prodshape;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 운영 모양 고정 데이터와 점검 조회문 틀(재설계 PR-0, 설계 14절 L1·L2).
 *
 * <p>빈 데이터베이스를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올리고 고정 데이터를 넣은 뒤 나머지 마이그레이션을 올린다
 * ({@link ProdShapeWorld#loadAtBaselineThenMigrate} — 응답 대조 뽑기 L4도 같은 길이다). 재설계 PR의 마이그레이션 시험(L1)이 이 순서를 그대로
 * 쓴다. 그 위에서 세 가지를 본다.
 *
 * <ul>
 *   <li>고정 데이터가 약속한 운영 모양을 정말 담았나(경우마다 한 줄 이상)
 *   <li>점검 조회문이 모두 0줄인가
 *   <li>점검마다 그 규칙을 깨 보면 점검이 잡거나 DB가 거절하나 — 늘 0줄인 헛된 점검을 막는다. 새 점검은 깨는 문장을 함께 들여야 한다
 * </ul>
 */
@Testcontainers
class ProdShapeWorldTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** 고정 데이터가 담아야 하는 운영 모양 — 이름은 보고에 그대로 쓰인다. 값은 그 모양의 줄 수를 세는 조회문. */
    private static final Map<String, String> CASES = new LinkedHashMap<>();

    /**
     * 점검 이름 → 그 규칙을 깨는 문장. 되돌리는 트랜잭션 안에서 돈다. 한 점검이 여러 자리를 보면 {@code 이름#자리}로 자리마다 하나씩 더 둔다 —
     * 자리 하나를 빠뜨린 점검도 잡힌다.
     */
    private static final Map<String, String> BREAKERS = new LinkedHashMap<>();

    /**
     * 지금 스키마에서는 DB 제약이 먼저 막는 점검 → 그 제약을 지우는 문장. 깨는 문장은 먼저 그대로 돌려 DB가 거절하는지 보고, 다음에 같은 savepoint
     * 안에서 제약을 지운 뒤 다시 돌려 점검 SQL 자체가 잡는지 본다. 재설계가 그 제약을 옮기면(예: ux_schedules_shift_day → 제약 트리거) 여기도 바뀐다.
     */
    private static final Map<String, String> DB_GUARDED = Map.of(
            "personal_shift_one_alive_per_day",
            "DROP TRIGGER schedule_shifts_one_per_day ON schedule_shifts;"
                    + " DROP TRIGGER schedules_shift_one_per_day ON schedules",
            "roster_published_cell_one_per_day",
            "DROP INDEX uq_roster_cells_live",
            "roster_published_status",
            "ALTER TABLE rosters DROP CONSTRAINT ck_rosters_published",
            "read_only_is_server_import",
            "ALTER TABLE schedule_origins DROP CONSTRAINT ck_schedule_origins_messenger_is_ai");

    /** 다른 근무표(0f..02 신청 받는 중)의 근무·포지션 — 부모를 거쳐 근무표를 아는 표를 깨는 데 쓴다. */
    private static final String OTHER_ROSTER_SHIFT =
            "(SELECT id FROM shift_types WHERE roster_id = '0f000000-0000-4000-8000-000000000002' AND rule_id = 'open')";

    private static final String OTHER_ROSTER_POSITION = "(SELECT id FROM roster_positions"
            + " WHERE roster_id = '0f000000-0000-4000-8000-000000000002' AND rule_id = 'cashier')";

    static {
        // ---- 사람·종류
        CASES.put("members (8+)", "SELECT CASE WHEN COUNT(*) >= 8 THEN 1 ELSE 0 END FROM users");
        CASES.put(
                "withdrawal-pending user",
                "SELECT COUNT(*) FROM users WHERE deleted_at IS NOT NULL AND anonymized_at IS NULL");
        // ---- 개인 일정 성격 여섯
        CASES.put("plain schedule", byType("PLAIN"));
        CASES.put(
                "todo (one-off) with done step",
                """
                SELECT COUNT(*) FROM schedules s JOIN schedule_categories c ON c.id = s.category_id
                 WHERE c.type = 'TODO' AND s.recurrence_rule = 'NONE'
                   AND EXISTS (SELECT 1 FROM schedule_step_checks k WHERE k.schedule_id = s.id)""");
        CASES.put(
                "todo (recurring) with step checks",
                """
                SELECT COUNT(*) FROM schedules s JOIN schedule_categories c ON c.id = s.category_id
                 WHERE c.type = 'TODO' AND s.recurrence_rule <> 'NONE'
                   AND EXISTS (SELECT 1 FROM schedule_step_checks k WHERE k.schedule_id = s.id)""");
        // 고아 단계 체크(지운 단계를 가리키는 줄)는 재설계 E가 옮기며 정리한다 — 옮기기 전에 있었는지는 ScheduleKindsOriginsMigrationTest가 본다.
        CASES.put(
                "challenge alone with completions",
                """
                SELECT COUNT(*) FROM schedules s JOIN schedule_categories c ON c.id = s.category_id
                 WHERE c.type = 'CHALLENGE' AND NOT EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = s.id)
                   AND EXISTS (SELECT 1 FROM schedule_checks d WHERE d.schedule_id = s.id)""");
        CASES.put(
                "challenge together with checks, periods (closed+open)",
                """
                SELECT COUNT(*) FROM schedules s JOIN schedule_categories c ON c.id = s.category_id
                 WHERE c.type = 'CHALLENGE'
                   AND EXISTS (SELECT 1 FROM schedule_checks k WHERE k.schedule_id = s.id AND k.user_id <> s.user_id)
                   AND EXISTS (SELECT 1 FROM schedule_member_periods p WHERE p.schedule_id = s.id AND p.ended_at IS NOT NULL)
                   AND EXISTS (SELECT 1 FROM schedule_member_periods p WHERE p.schedule_id = s.id AND p.ended_at IS NULL)""");
        CASES.put(
                "anniversary with since_year and milestones",
                """
                SELECT COUNT(*) FROM schedule_anniversaries WHERE since_year IS NOT NULL AND milestone_days IS NOT NULL""");
        CASES.put(
                "itinerary with course stops",
                """
                SELECT COUNT(*) FROM schedules s WHERE EXISTS (SELECT 1 FROM schedule_course_stops o WHERE o.schedule_id = s.id)""");
        CASES.put(
                "personal shift with shift type",
                """
                SELECT COUNT(*) FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
                  JOIN schedules s ON s.id = f.schedule_id WHERE st.category_id IS NOT NULL AND s.deleted_at IS NULL""");
        // PR-C: 시간대를 지운 근무는 복사값으로 만든 소속 없는 지움 표시 시간대를 가리킨다.
        CASES.put(
                "personal shift whose shift type was deleted",
                """
                SELECT COUNT(*) FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
                 WHERE st.category_id IS NULL AND st.roster_id IS NULL AND st.deleted_at IS NOT NULL""");
        CASES.put(
                "deleted personal shift on the same day and type as an alive one",
                """
                SELECT COUNT(*) FROM schedule_shifts d JOIN schedules ds ON ds.id = d.schedule_id
                  JOIN schedule_shifts a ON a.shift_type_id = d.shift_type_id AND a.shift_date = d.shift_date
                  JOIN schedules s ON s.id = a.schedule_id
                 WHERE ds.deleted_at IS NOT NULL AND s.deleted_at IS NULL""");
        CASES.put(
                "recurring schedule with occurrence overrides",
                """
                SELECT COUNT(DISTINCT schedule_id) FROM schedule_occurrence_overrides""");
        CASES.put(
                "schedule without category",
                """
                SELECT COUNT(*) FROM schedules WHERE category_id IS NULL AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = schedules.id)""");
        CASES.put(
                "deleted personal schedule (APP and PROPOSAL)",
                """
                SELECT CASE WHEN COUNT(DISTINCT deleted_via) = 2 THEN 1 ELSE 0 END FROM schedules
                 WHERE NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = schedules.id) AND deleted_via IN ('APP', 'PROPOSAL')""");
        // ---- 공유·출처
        CASES.put(
                "shared schedule with link, members and edit history",
                """
                SELECT COUNT(*) FROM schedules s
                 WHERE NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)
                   AND EXISTS (SELECT 1 FROM schedule_share_links l WHERE l.schedule_id = s.id)
                   AND EXISTS (SELECT 1 FROM schedule_edit_history h WHERE h.schedule_id = s.id AND h.kind = 'EDITED')""");
        CASES.put(
                "shared schedule edited before 10-09 (last edit, no history)",
                """
                SELECT COUNT(*) FROM schedules s
                 WHERE EXISTS (SELECT 1 FROM schedule_edit_history h
                                WHERE h.schedule_id = s.id AND h.kind = 'EDITED' AND h.changes_enc IS NULL)
                   AND NOT EXISTS (SELECT 1 FROM schedule_edit_history h WHERE h.schedule_id = s.id AND h.changes_enc IS NOT NULL)""");
        CASES.put(
                "AI origin (interpretation)",
                "SELECT COUNT(*) FROM schedule_origins o WHERE o.kind = 'AI' AND o.interpretation_id IS NOT NULL"
                        + " AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = o.schedule_id)");
        CASES.put(
                "messenger origin (room)",
                "SELECT COUNT(*) FROM schedule_origins WHERE room_id IS NOT NULL AND platform IS NOT NULL");
        CASES.put(
                "device pair (CALENDAR, writable)",
                """
                SELECT COUNT(*) FROM schedules s JOIN calendar_event_links l ON l.schedule_id = s.id
                  JOIN calendar_connections c ON c.id = l.connection_id
                 WHERE c.reader = 'DEVICE'
                   AND EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id AND o.kind = 'CALENDAR_DEVICE')""");
        CASES.put(
                "server import (CALENDAR, read only)",
                """
                SELECT COUNT(*) FROM schedules s JOIN calendar_event_links l ON l.schedule_id = s.id
                  JOIN calendar_connections c ON c.id = l.connection_id
                 WHERE c.reader = 'SERVER'
                   AND EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id AND o.kind = 'CALENDAR_SERVER')""");
        CASES.put(
                "manual schedule exported to the device",
                """
                SELECT COUNT(*) FROM schedules s JOIN calendar_event_links l ON l.schedule_id = s.id
                 WHERE l.origin = 'EXPORTED' AND NOT EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id)""");
        // ---- 모임
        CASES.put(
                "team ACTIVE",
                "SELECT COUNT(*) FROM teams WHERE status = 'ACTIVE' AND moderated_hidden_at IS NULL AND deleted_at IS NULL");
        CASES.put("team ARCHIVED", "SELECT COUNT(*) FROM teams WHERE status = 'ARCHIVED'");
        CASES.put(
                "team PENDING_DELETE",
                "SELECT COUNT(*) FROM teams WHERE status = 'PENDING_DELETE' AND moderated_hidden_at IS NULL AND deleted_at IS NULL");
        CASES.put("team hidden by an operator", "SELECT COUNT(*) FROM teams WHERE moderated_hidden_at IS NOT NULL");
        CASES.put(
                "team hidden and pending delete past its purge time",
                """
                SELECT COUNT(*) FROM teams WHERE moderated_hidden_at IS NOT NULL AND status = 'PENDING_DELETE' AND deleted_at IS NULL
                   AND delete_requested_at + interval '7 days' < now()""");
        CASES.put(
                "purged team (tombstone teams row made from deleted_team_id, PR-D)",
                """
                SELECT COUNT(*) FROM teams t WHERE t.deleted_at IS NOT NULL AND t.name_enc IS NULL AND t.delete_requested_at IS NULL
                   AND EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.team_id = t.id)""");
        CASES.put(
                "purged team roster shift (no roster cell, no longer a shift)",
                """
                SELECT COUNT(*) FROM schedules s JOIN team_schedules ts ON ts.schedule_id = s.id JOIN teams t ON t.id = ts.team_id
                  JOIN team_schedule_invites i ON i.schedule_id = s.id
                 WHERE t.deleted_at IS NOT NULL AND i.scope = 'SELECTED_CLOSED'
                   AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.schedule_id = s.id)
                   AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id)""");
        CASES.put("re-issued invite (generation 2)", "SELECT COUNT(*) FROM team_invites WHERE generation > 1");
        CASES.put(
                "pending join request and kick denial",
                """
                SELECT LEAST((SELECT COUNT(*) FROM team_join_requests WHERE status = 'PENDING'), (SELECT COUNT(*) FROM team_invite_denials))""");
        // ---- 모임 일정
        CASES.put("team schedule audience ALL", "SELECT COUNT(*) FROM team_schedule_invites WHERE scope = 'ALL'");
        CASES.put(
                "team schedule audience SELECTED (not roster)",
                """
                SELECT COUNT(*) FROM team_schedule_invites i WHERE i.scope IN ('SELECTED_OPEN', 'SELECTED_CLOSED')
                   AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = i.schedule_id)""");
        CASES.put(
                "team schedule with participants can edit",
                "SELECT COUNT(*) FROM team_schedules WHERE participants_can_edit");
        CASES.put(
                "team schedule handed over",
                "SELECT COUNT(*) FROM schedule_edit_history WHERE kind = 'HANDED_OVER' AND changes_enc IS NULL");
        CASES.put("team schedule occurrence skip", "SELECT COUNT(*) FROM schedule_member_skips");
        CASES.put(
                "team schedule invite (pending/accepted/declined) and apply",
                """
                SELECT CASE WHEN COUNT(DISTINCT kind || status) >= 4 THEN 1 ELSE 0 END FROM team_schedule_requests
                 WHERE kind IN ('INVITE', 'APPLY')""");
        CASES.put(
                "team challenge with a member skipping an occurrence",
                """
                SELECT COUNT(*) FROM team_schedules s WHERE s.kind = 'CHALLENGE'
                   AND EXISTS (SELECT 1 FROM schedule_member_skips k WHERE k.schedule_id = s.schedule_id)
                   AND EXISTS (SELECT 1 FROM schedule_checks c WHERE c.schedule_id = s.schedule_id)""");
        CASES.put("team schedule reconfirm", "SELECT COUNT(*) FROM team_schedule_requests WHERE kind = 'RECONFIRM'");
        CASES.put("team schedule of kind TODO", "SELECT COUNT(*) FROM team_schedules WHERE kind = 'TODO'");
        CASES.put(
                "team schedule hidden with its team (by team state, PR-D)",
                """
                SELECT COUNT(*) FROM team_schedules ts JOIN teams t ON t.id = ts.team_id JOIN schedules s ON s.id = ts.schedule_id
                 WHERE s.deleted_at IS NULL AND t.deleted_at IS NULL
                   AND (t.status = 'PENDING_DELETE' OR t.moderated_hidden_at IS NOT NULL)""");
        // ---- 투표
        CASES.put(
                "time poll open and decided",
                """
                SELECT LEAST((SELECT COUNT(*) FROM team_time_polls WHERE status = 'OPEN'),
                             (SELECT COUNT(*) FROM team_time_polls WHERE status = 'DECIDED' AND schedule_id IS NOT NULL))""");
        // ---- 근무표
        // 근무표 칸은 PR-B부터 게시본(roster_cells, 빠진 칸 retired 포함)·다듬기(roster_draft_cells)다 — 옛 차수 모양은 옮긴 뒤 모양으로 센다.
        CASES.put(
                "roster published three times (revisions 1..3)",
                """
                SELECT COUNT(*) FROM rosters r WHERE r.published_revision = 3
                   AND EXISTS (SELECT 1 FROM roster_cells c WHERE c.roster_id = r.id AND c.retired_at IS NOT NULL)""");
        CASES.put(
                "draft revision (published + 1)",
                """
                SELECT COUNT(*) FROM roster_draft_cells d JOIN rosters r ON r.id = d.roster_id WHERE r.published_revision > 0""");
        CASES.put(
                "past cell kept across republish",
                """
                SELECT COUNT(*) FROM roster_cells c JOIN rosters r ON r.id = c.roster_id
                 WHERE c.retired_at IS NULL AND c.work_date < CURRENT_DATE AND c.schedule_id IS NOT NULL
                   AND r.published_revision > 1""");
        CASES.put(
                "past changed cell (old revision keeps the schedule)",
                """
                SELECT COUNT(*) FROM roster_cells a JOIN schedules s ON s.id = a.schedule_id
                 WHERE a.retired_at IS NOT NULL AND a.work_date < CURRENT_DATE AND s.deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM roster_cells n WHERE n.roster_id = a.roster_id AND n.retired_at IS NULL
                                  AND n.work_date = a.work_date AND n.shift_type_id = a.shift_type_id AND n.schedule_id IS NULL)""");
        CASES.put(
                "started shift of a member who left the roster",
                """
                SELECT COUNT(*) FROM schedules s JOIN roster_cells c ON c.schedule_id = s.id
                  JOIN roster_members m ON m.roster_id = c.roster_id AND m.member_id = c.member_id
                 WHERE s.deleted_at IS NULL AND m.removed_at IS NOT NULL AND s.start_at < now()""");
        CASES.put(
                "roster member left the team (TEAM_LEFT) and removed (REMOVED)",
                """
                SELECT CASE WHEN COUNT(DISTINCT reason) = 2 THEN 1 ELSE 0 END
                  FROM (SELECT CASE WHEN EXISTS (SELECT 1 FROM team_members tm
                                                  WHERE tm.team_id = r.team_id AND tm.user_id = ma.user_id AND tm.left_at IS NULL
                                                    AND tm.joined_at <= m.removed_at) THEN 'REMOVED' ELSE 'TEAM_LEFT' END AS reason
                          FROM roster_members m JOIN rosters r ON r.id = m.roster_id
                          JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                         WHERE m.removed_at IS NOT NULL) x""");
        CASES.put(
                "roster schedules deleted via ROSTER and TEAM",
                """
                SELECT CASE WHEN COUNT(DISTINCT deleted_via) = 2 THEN 1 ELSE 0 END FROM schedules s
                 WHERE EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id) AND deleted_via IN ('ROSTER', 'TEAM')""");
        CASES.put(
                "open SWAP and OPEN_CALL",
                """
                SELECT CASE WHEN COUNT(DISTINCT kind) = 2 THEN 1 ELSE 0 END FROM roster_swaps
                 WHERE status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL')""");
        CASES.put(
                "applied swap marked on published and draft cells",
                """
                SELECT COUNT(*) FROM roster_swaps w WHERE w.status = 'APPLIED'
                   AND EXISTS (SELECT 1 FROM roster_cells c WHERE c.swap_id = w.id AND c.retired_at IS NULL)
                   AND EXISTS (SELECT 1 FROM roster_draft_cells d WHERE d.swap_id = w.id)""");
        CASES.put("ask (pending)", "SELECT COUNT(*) FROM roster_asks WHERE status = 'PENDING'");
        CASES.put(
                "solve candidates: chosen FULL and applied FILL with undo snapshot",
                """
                SELECT LEAST((SELECT COUNT(*) FROM roster_candidates WHERE chosen_at IS NOT NULL AND applied_at IS NULL),
                             (SELECT COUNT(*) FROM roster_candidates d WHERE d.applied_at IS NOT NULL AND d.undone_at IS NULL
                                 AND EXISTS (SELECT 1 FROM roster_draft_undo_cells u WHERE u.candidate_id = d.id)))""");
        // 다시 보낸 앞 줄(지움 표시)은 PR-B가 지운다(최신만) — 그 줄이 있었고 사라졌는지는 RosterCellsMigrationTest가 옮기기 전후로 본다.
        CASES.put(
                "request with days (re-sent: latest only)",
                """
                SELECT COUNT(*) FROM roster_requests q
                 WHERE EXISTS (SELECT 1 FROM roster_request_days d WHERE d.roster_id = q.roster_id AND d.member_id = q.member_id)""");
        CASES.put("day demands", "SELECT COUNT(*) FROM roster_day_demands");
        CASES.put(
                "overtime on a personal and a roster shift",
                """
                SELECT LEAST((SELECT COUNT(*) FROM shift_overtimes o JOIN schedule_shifts f ON f.schedule_id = o.schedule_id
                                JOIN shift_types st ON st.id = f.shift_type_id WHERE st.roster_id IS NULL),
                             (SELECT COUNT(*) FROM shift_overtimes o JOIN schedule_shifts f ON f.schedule_id = o.schedule_id
                                JOIN shift_types st ON st.id = f.shift_type_id WHERE st.roster_id IS NOT NULL))""");
        CASES.put(
                "team roster shift marked SHIFT",
                "SELECT COUNT(*) FROM team_schedules t JOIN schedules s ON s.id = t.schedule_id"
                        + " WHERE t.kind = 'SHIFT' AND s.deleted_at IS NULL");
        CASES.put(
                "shift end question answered and unanswered",
                """
                SELECT LEAST((SELECT COUNT(*) FROM shift_overtime_asks WHERE answer IS NULL),
                             (SELECT COUNT(*) FROM shift_overtime_asks WHERE answer IS NOT NULL))""");
        CASES.put("deleted roster", "SELECT COUNT(*) FROM rosters WHERE deleted_at IS NOT NULL");
        CASES.put(
                "alive unpublished roster with draft cells",
                """
                SELECT COUNT(*) FROM rosters r WHERE r.deleted_at IS NULL AND r.published_revision = 0
                   AND EXISTS (SELECT 1 FROM roster_draft_cells d WHERE d.roster_id = r.id)""");
        CASES.put(
                "choosing roster with two unchosen candidates",
                """
                SELECT COUNT(*) FROM rosters r WHERE r.status = 'CHOOSING'
                   AND (SELECT COUNT(*) FROM roster_candidates d JOIN roster_solve_runs s ON s.id = d.run_id
                         WHERE s.roster_id = r.id AND d.chosen_at IS NULL) >= 2""");
        // ---- 더 담은 것(PR-0b)
        CASES.put(
                "hidden team without an owner (owner withdrew)",
                """
                SELECT COUNT(*) FROM teams t WHERE t.moderated_hidden_at IS NOT NULL
                   AND NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL)""");
        CASES.put(
                "team messenger connection with a room shared by an interpretation and a schedule",
                """
                SELECT COUNT(*) FROM integration_connections c JOIN integration_rooms r ON r.connection_id = c.id
                 WHERE c.team_id IS NOT NULL
                   AND EXISTS (SELECT 1 FROM interpretations i WHERE i.source_room_id = r.external_room_id)
                   AND EXISTS (SELECT 1 FROM schedule_origins o WHERE o.room_id = r.external_room_id)""");
        CASES.put("user block", "SELECT COUNT(*) FROM user_blocks");

        BREAKERS.put(
                "personal_shift_one_alive_per_day",
                "UPDATE schedules SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL"
                        + " WHERE id = '5c000000-0000-4000-8000-000000000204'; SET CONSTRAINTS ALL IMMEDIATE");
        // 근무표 근무(서연의 G를 같은 서연의 H와 같은 날·같은 시간대로). 트리거는 커밋 때 보므로 이 문장은 거절되지 않고 점검 SQL이 잡는다.
        BREAKERS.put(
                "personal_shift_one_alive_per_day#roster",
                "UPDATE schedule_shifts SET shift_date = (SELECT shift_date FROM schedule_shifts"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000508'),"
                        + " shift_type_id = (SELECT shift_type_id FROM schedule_shifts"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000508')"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "roster_published_cell_one_per_day",
                "INSERT INTO roster_cells (id, roster_id, member_id, work_date, shift_type_id, position_id, origin, created_at,"
                        + " updated_at) SELECT gen_random_uuid(), roster_id, member_id, work_date, shift_type_id, position_id, origin,"
                        + " now(), now() FROM roster_cells WHERE id = '0a000000-0000-4000-8000-000000000304'");
        BREAKERS.put(
                "roster_member_has_one_kind",
                "DELETE FROM roster_member_accounts WHERE (roster_id, member_id) IN"
                        + " (SELECT roster_id, member_id FROM roster_member_accounts ORDER BY roster_id, member_id LIMIT 1)");
        BREAKERS.put(
                "roster_member_has_one_kind#both",
                "INSERT INTO roster_member_guests (roster_id, member_id, name)"
                        + " SELECT roster_id, member_id, '손님' FROM roster_member_accounts ORDER BY roster_id, member_id LIMIT 1");
        BREAKERS.put(
                "shift_row_in_shift_category",
                "UPDATE schedules SET category_id = 'ca000002-0000-4000-8000-000000000001'"
                        + " WHERE id = '5c000000-0000-4000-8000-000000000201'");
        BREAKERS.put(
                "shift_row_in_shift_category#roster",
                "UPDATE team_schedules SET kind = 'PLAIN' WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "shift_category_schedule_has_shift_row",
                "UPDATE schedules SET category_id = 'ca000001-0000-4000-8000-000000000006'"
                        + " WHERE id = '5c000000-0000-4000-8000-000000000101'");
        BREAKERS.put(
                "shift_category_schedule_has_shift_row#roster",
                "DELETE FROM schedule_shifts WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "team_schedule_has_no_category_or_color",
                "UPDATE schedules SET color = '#000000' WHERE id = '5c000000-0000-4000-8000-000000000451'");
        BREAKERS.put(
                "roster_schedule_is_linked_by_its_roster",
                "UPDATE roster_cells SET schedule_id = NULL WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "roster_schedule_is_linked_by_its_roster#type",
                "UPDATE roster_cells SET shift_type_id = (SELECT id FROM shift_types"
                        + " WHERE roster_id = '0f000000-0000-4000-8000-000000000001' AND rule_id = 'night')"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "roster_cell_points_to_its_roster_schedule",
                "UPDATE roster_cells SET schedule_id = '5c000000-0000-4000-8000-000000000101'"
                        + " WHERE id = '0a000000-0000-4000-8000-000000000302'");
        BREAKERS.put(
                "roster_cell_points_to_its_roster_schedule#roster",
                "UPDATE schedule_shifts SET shift_type_id = " + OTHER_ROSTER_SHIFT
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000507'");
        BREAKERS.put(
                "shift_revision_known",
                "UPDATE schedule_shifts SET shift_type_revision = 9"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000201'");
        // 부모를 거쳐야 근무표를 아는 표 넷 — 다른 근무표(0f..02)의 근무·포지션을 가리키게 한다.
        BREAKERS.put(
                "roster_shift_and_position_ids_known",
                "UPDATE roster_candidate_cells SET position_id = " + OTHER_ROSTER_POSITION
                        + " WHERE candidate_id = 'cd000000-0000-4000-8000-000000000001' AND sort_order = 0");
        BREAKERS.put(
                "roster_shift_and_position_ids_known#candidate_cells",
                "UPDATE roster_candidate_cells SET shift_type_id = " + OTHER_ROSTER_SHIFT
                        + " WHERE candidate_id = 'cd000000-0000-4000-8000-000000000003' AND sort_order = 0");
        BREAKERS.put(
                "roster_shift_and_position_ids_known#undo_cells",
                "UPDATE roster_draft_undo_cells SET shift_type_id = " + OTHER_ROSTER_SHIFT
                        + " WHERE candidate_id = 'cd000000-0000-4000-8000-000000000002' AND sort_order = 0");
        BREAKERS.put(
                "roster_shift_and_position_ids_known#shortages",
                "INSERT INTO roster_solve_shortages (run_id, sort_order, work_date, shift_type_id, position_id, needed, available)"
                        + " SELECT '50000000-0000-4000-8000-000000000001', 0, DATE '2026-01-01', " + OTHER_ROSTER_SHIFT
                        + ", NULL, 1, 0");
        BREAKERS.put(
                "roster_shift_and_position_ids_known#swap_cells",
                "UPDATE roster_swap_cells SET shift_type_id = " + OTHER_ROSTER_SHIFT
                        + " WHERE swap_id = '5e000000-0000-4000-8000-000000000004'");
        BREAKERS.put(
                "roster_open_swap_cell_unique",
                "INSERT INTO roster_swaps (id, roster_id, kind, requester_id, status, deadline, owner_approval, created_at, updated_at)"
                        + " VALUES ('5e000000-0000-4000-8000-0000000000ff', '0f000000-0000-4000-8000-000000000001', 'OPEN_CALL',"
                        + " 'a1000000-0000-4000-8000-000000000003', 'PENDING_ACCEPT', now() + interval '1 day', TRUE, now(), now());"
                        + " INSERT INTO roster_swap_cells (swap_id, side, user_id, work_date, shift_type_id, position_id)"
                        + " SELECT '5e000000-0000-4000-8000-0000000000ff', side, user_id, work_date, shift_type_id, position_id"
                        + " FROM roster_swap_cells WHERE swap_id = '5e000000-0000-4000-8000-000000000003'");
        BREAKERS.put(
                "roster_published_status",
                "UPDATE rosters SET status = 'EDITING' WHERE id = '0f000000-0000-4000-8000-000000000001'");
        BREAKERS.put(
                "team_one_owner",
                "UPDATE team_members SET left_at = now(), left_reason = 'LEFT'"
                        + " WHERE team_id = '7e000000-0000-4000-8000-000000000001' AND role = 'OWNER'");
        BREAKERS.put(
                "deleted_team_schedules_are_deleted",
                "UPDATE schedules SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL"
                        + " WHERE id = '5c000000-0000-4000-8000-000000000451'");
        BREAKERS.put(
                "deleted_team_is_cleared",
                "UPDATE teams SET name_enc = '\\x00'::bytea WHERE id = '7e000000-0000-4000-8000-000000000006'");
        BREAKERS.put(
                "deleted_team_is_cleared#invite",
                "INSERT INTO team_invites (team_id, generation, token_hash, token_enc, code_hash, code_enc, issued_by, issued_at,"
                        + " expires_at) VALUES ('7e000000-0000-4000-8000-000000000006', 1, '\\x01'::bytea, '\\x01'::bytea,"
                        + " '\\x02'::bytea, '\\x02'::bytea, NULL, now(), now() + interval '1 day')");
        BREAKERS.put(
                "team_schedule_invite_matches_kind",
                "DELETE FROM team_schedule_invites WHERE schedule_id = '5c000000-0000-4000-8000-000000000401'");
        BREAKERS.put(
                "team_schedule_invite_matches_kind#shift",
                "INSERT INTO team_schedule_invites (schedule_id, scope) VALUES ('5c000000-0000-4000-8000-000000000507', 'ALL')");
        // 서버가 가져온 일정(0116)의 출처 줄에 메신저 방을 — ck_schedule_origins_messenger_is_ai가 먼저 막는다.
        BREAKERS.put(
                "read_only_is_server_import",
                "UPDATE schedule_origins SET platform = 'discord', room_id = 'ROOM-X'"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000116'");
        // 기념일(0107)을 기본 종류로 옮긴다 — 성격이 기념일이 아닌데 기념일 줄이 남는다.
        BREAKERS.put(
                "anniversary_row_in_anniversary_kind",
                "UPDATE schedules SET category_id = 'ca000001-0000-4000-8000-000000000001'"
                        + " WHERE id = '5c000000-0000-4000-8000-000000000107'");
        // 모임 일정(월례회의, 성격 PLAIN)에 기념일 줄.
        BREAKERS.put(
                "anniversary_row_in_anniversary_kind#team",
                "INSERT INTO schedule_anniversaries (schedule_id, since_year) VALUES ('5c000000-0000-4000-8000-000000000401', 2020)");
        // 반복 없는 할 일(0103)의 체크를 다른 날로.
        BREAKERS.put(
                "one_off_step_check_on_start_day",
                "UPDATE schedule_step_checks SET occurrence_date = occurrence_date + 1"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000103'");
    }

    @BeforeAll
    static void loadTheWorldAtTheBaselineThenMigrateTheRest() {
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), ProdShapeWorld.today());
    }

    @Test
    void theWorldHoldsEveryProductionShapeItPromises() throws SQLException {
        List<String> missing = new ArrayList<>();
        try (Connection connection = connect()) {
            for (Map.Entry<String, String> shape : CASES.entrySet()) {
                if (count(connection, shape.getValue()) < 1) {
                    missing.add(shape.getKey());
                }
            }
        }

        assertThat(missing).as("고정 데이터에 빠진 운영 모양").isEmpty();
    }

    @Test
    void everyCheckFindsNothingInTheWorld() throws SQLException {
        List<String> broken = new ArrayList<>();
        try (Connection connection = connect()) {
            for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
                long rows = count(connection, check.countSql());
                if (rows > 0) {
                    broken.add(check.name() + " → " + rows);
                }
            }
        }

        assertThat(ProdShapeChecks.all()).isNotEmpty();
        assertThat(broken).as("고정 데이터가 어긴 점검").isEmpty();
    }

    /**
     * 깨 보면 점검이 잡는다. DB 제약이 먼저 막는 점검({@link #DB_GUARDED})은 DB가 거절하는지 보고, 같은 savepoint 안에서 제약을 지운 뒤 다시 깨
     * 점검 SQL 자체도 잡는지 본다 — 재설계가 제약을 옮긴 날 그 점검이 헛것이 아니게.
     */
    @Test
    void everyCheckCatchesItsOwnBreakage() throws SQLException {
        List<ProdShapeChecks.Check> checks = ProdShapeChecks.all();
        assertThat(BREAKERS.keySet().stream().map(ProdShapeWorldTest::checkOf).distinct())
                .as("점검마다 깨는 문장이 있어야 한다")
                .containsExactlyInAnyOrderElementsOf(
                        checks.stream().map(ProdShapeChecks.Check::name).toList());
        Map<String, ProdShapeChecks.Check> byName = new LinkedHashMap<>();
        checks.forEach(check -> byName.put(check.name(), check));

        List<String> vacuous = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            for (Map.Entry<String, String> breaker : BREAKERS.entrySet()) {
                ProdShapeChecks.Check check = byName.get(checkOf(breaker.getKey()));
                Savepoint before = connection.setSavepoint();
                try (Statement statement = connection.createStatement()) {
                    statement.execute(breaker.getValue());
                    if (count(connection, check.countSql()) == 0) {
                        vacuous.add(breaker.getKey());
                    }
                } catch (SQLException refusedByTheDatabase) {
                    // 제약 위반(23xxx)만 거절로 센다. 문법·이름 오류면 깨는 문장이 틀린 것이다.
                    refused.add(
                            refusedByTheDatabase.getSQLState().startsWith("23")
                                    ? breaker.getKey()
                                    : breaker.getKey() + " (not a constraint: " + refusedByTheDatabase.getMessage()
                                            + ")");
                } finally {
                    connection.rollback(before);
                }
            }
            for (Map.Entry<String, String> guarded : DB_GUARDED.entrySet()) {
                Savepoint before = connection.setSavepoint();
                try (Statement statement = connection.createStatement()) {
                    statement.execute(guarded.getValue());
                    statement.execute(BREAKERS.get(guarded.getKey()));
                    if (count(connection, byName.get(guarded.getKey()).countSql()) == 0) {
                        vacuous.add(guarded.getKey() + " (constraint dropped)");
                    }
                } finally {
                    connection.rollback(before);
                }
            }
            connection.rollback();
        }

        assertThat(vacuous).as("깨도 0줄인 점검").isEmpty();
        assertThat(refused)
                .as("DB가 거절해 점검까지 가지 못한 것 — 문장이 틀려서가 아니라 제약 때문이어야 한다")
                .containsExactlyInAnyOrderElementsOf(DB_GUARDED.keySet());
    }

    private static String checkOf(String breaker) {
        int variant = breaker.indexOf('#');
        return variant < 0 ? breaker : breaker.substring(0, variant);
    }

    private static String byType(String type) {
        return "SELECT COUNT(*) FROM schedules s JOIN schedule_categories c ON c.id = s.category_id WHERE c.type = '"
                + type + "' AND s.deleted_at IS NULL";
    }

    private static long count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
