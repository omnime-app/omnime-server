package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.team.block.BlockedPairTeams;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-D로 옮긴 운영 모양 세계에서 모임을 쓰는 길을 돌린다(L1의 "옮긴 뒤 쓰기"). 세계는 응답 대조와 같은 길로 만든다
 * ({@link ProdShapeWorld#loadAtBaselineThenMigrate}). 읽기는 실제 HTTP, 쓰기는 앱이 부르는 유스케이스를 그대로 부른다.
 *
 * <ul>
 *   <li>옮긴 모임이 옛 모습으로 보인다 — 숨긴 모임은 없는 모임, 삭제 대기 모임은 모임장에게만
 *   <li>정리 작업이 운영자가 숨긴 삭제 대기 모임도 정리한다(설계 8절 — 전에는 영원히 남았다). 정리는 지움 표시다 — 이름·초대 해시를 비우고 멤버·일정은
 *       남긴다
 *   <li>근무표 다시 게시가 그대로 된다
 *   <li>모임 삭제 대기 → 되살리기에서 모임 일정이 모임 상태로 숨었다 돌아온다
 *   <li>모임장 넘기기 · 나가기(넘겨받기 — 수정 기록 HANDED_OVER, 앱 목록에는 안 보임) · 내보내기 · 차단 · 다시 들어오기(그 줄을 되살림)
 *   <li>모임 일정 만들기(누구에게 줄) · 참여 신청 · 신청 받기
 *   <li>계정 파기 뒤 모임 일정·투표가 남고 남의 참여 기록이 남는다
 * </ul>
 *
 * 걸음마다 점검 조회문이 0줄이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(RosterCellsMigratedWorldE2ETest.NoOutsideAi.class)
class TeamsMigratedWorldE2ETest {

    private static final BlankPostgres POSTGRES = new BlankPostgres();
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static final LocalDate TODAY = ProdShapeWorld.today();
    private static final UUID JISU = id("a1000000-0000-4000-8000-000000000001");
    private static final UUID MINJI = id("a1000000-0000-4000-8000-000000000002");
    private static final UUID SEOYEON = id("a1000000-0000-4000-8000-000000000003");
    private static final UUID JUNHO = id("a1000000-0000-4000-8000-000000000004");
    private static final UUID DOYUN = id("a1000000-0000-4000-8000-000000000006");
    private static final UUID PENDING_WITHDRAWAL = id("a1000000-0000-4000-8000-000000000008");
    private static final UUID CAFE = id("7e000000-0000-4000-8000-000000000001");
    private static final UUID BOOK = id("7e000000-0000-4000-8000-000000000002");
    private static final UUID HIKING = id("7e000000-0000-4000-8000-000000000003");
    private static final UUID HIDDEN = id("7e000000-0000-4000-8000-000000000004");
    private static final UUID HIDDEN_PAST_PURGE = id("7e000000-0000-4000-8000-000000000005");
    private static final String CAFE_ROSTER = "0f000000-0000-4000-8000-000000000001";

    static {
        POSTGRES.start();
        REDIS.start();
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), TODAY);
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TokenIssuer tokens;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdvanceTeamLifecycle lifecycle;

    @Autowired
    private DeleteTeam deleteTeam;

    @Autowired
    private RestoreTeam restoreTeam;

    @Autowired
    private TransferTeamOwnership transferTeamOwnership;

    @Autowired
    private LeaveTeam leaveTeam;

    @Autowired
    private KickTeamMember kickTeamMember;

    @Autowired
    private BlockedPairTeams blockedPairTeams;

    @Autowired
    private JoinTeam joinTeam;

    @Autowired
    private AcceptJoinRequest acceptJoinRequest;

    @Autowired
    private TeamSchedules teamSchedules;

    @Autowired
    private WithdrawnUserPurger withdrawnUserPurger;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void everyTeamWritePathAfterTheMigrationKeepsTheTeamsSoftDeletedAndTheChecksClean() throws Exception {
        theWorldHolds("옮긴 직후");

        // ---- 0. 옮긴 모임이 옛 모습으로 보인다.
        assertThat(myTeams(JISU)).contains(CAFE.toString(), BOOK.toString()).doesNotContain(HIDDEN.toString());
        assertThat(myTeams(DOYUN))
                .contains(CAFE.toString(), BOOK.toString(), HIKING.toString())
                .doesNotContain(HIDDEN_PAST_PURGE.toString());
        assertThat(myTeams(MINJI)).as("삭제 대기 모임은 모임장에게만").doesNotContain(HIKING.toString());

        // ---- 1. 정리 작업: 운영자가 숨긴 삭제 대기 모임도 정리된다(설계 8절). 정리는 지움 표시다.
        assertThat(lifecycle.purgeDue(10)).isEqualTo(1);
        Map<String, Object> purged = jdbc.queryForMap(
                """
                SELECT t.deleted_at IS NOT NULL AS deleted, t.name_enc IS NULL AS nameless, t.status,
                       (SELECT COUNT(*) FROM team_members m WHERE m.team_id = t.id) AS members,
                       (SELECT COUNT(*) FROM team_invites i WHERE i.team_id = t.id AND i.code_hash IS NULL
                           AND i.token_hash IS NULL AND i.revoked_at IS NOT NULL) AS cleared_invites,
                       (SELECT s.deleted_via FROM schedules s WHERE s.id = '5c000000-0000-4000-8000-000000000441') AS schedule
                  FROM teams t WHERE t.id = ?
                """,
                HIDDEN_PAST_PURGE);
        assertThat(purged)
                .containsEntry("deleted", true)
                .containsEntry("nameless", true)
                .containsEntry("status", "PENDING_DELETE")
                .containsEntry("members", 1L)
                .containsEntry("cleared_invites", 1L)
                .containsEntry("schedule", "TEAM_DELETED");
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NULL FROM teams WHERE id = ?", Boolean.class, HIKING))
                .as("정리 시각 전인 삭제 대기 모임은 그대로")
                .isTrue();
        assertThat(lifecycle.purgeDue(10)).as("한 번만 정리한다").isZero();
        assertThat(myTeams(DOYUN)).doesNotContain(HIDDEN_PAST_PURGE.toString());
        theWorldHolds("정리 작업 뒤");

        // ---- 2. 근무표 다시 게시가 그대로 된다.
        ResponseEntity<String> publish = send(JISU, HttpMethod.POST, "/v1/rosters/" + CAFE_ROSTER + "/publish", "{}");
        if (publish.getStatusCode() == HttpStatus.CONFLICT) {
            int open = json.readTree(publish.getBody())
                    .get("details")
                    .get(0)
                    .get("openWarnings")
                    .asInt();
            publish = send(
                    JISU,
                    HttpMethod.POST,
                    "/v1/rosters/" + CAFE_ROSTER + "/publish",
                    "{\"confirmedOpenWarnings\":" + open + "}");
        }
        ok(publish);
        theWorldHolds("다시 게시 뒤");

        // ---- 3. 삭제 대기 → 되살리기: 모임 일정이 모임 상태로 숨었다 돌아온다(일정을 고치지 않는다).
        String lastReading = "5c000000-0000-4000-8000-000000000411";
        assertThat(range(DOYUN, -15, -10)).contains(lastReading);
        deleteTeam.delete(DOYUN, BOOK);
        assertThat(range(DOYUN, -15, -10)).as("삭제 대기 모임의 일정은 숨는다").doesNotContain(lastReading);
        restoreTeam.restore(DOYUN, BOOK);
        assertThat(range(DOYUN, -15, -10)).contains(lastReading);
        theWorldHolds("삭제 대기·되살리기 뒤");

        // ---- 4. 모임장 넘기기 → 옛 모임장이 나가며 일정을 넘긴다(넘겨받기).
        transferTeamOwnership.transfer(JISU, CAFE, MINJI);
        assertThat(owners(CAFE)).containsExactly(MINJI.toString());
        Map<UUID, UUID> managers = new HashMap<>();
        for (ScheduleHandover handover : teamSchedules.handoverNeededBy(CAFE, JISU)) {
            managers.put(handover.scheduleId(), handover.candidates().getFirst());
        }
        assertThat(managers).isNotEmpty();
        leaveTeam.leave(JISU, CAFE, managers);
        assertThat(memberRow(CAFE, JISU)).containsEntry("left_reason", "LEFT").containsEntry("left", true);
        for (Map.Entry<UUID, UUID> handed : managers.entrySet()) {
            assertThat(jdbc.queryForObject(
                            """
                            SELECT COUNT(*) FROM schedules s
                              JOIN schedule_edit_history h ON h.schedule_id = s.id AND h.kind = 'HANDED_OVER'
                                                          AND h.editor_id = s.user_id
                             WHERE s.id = ? AND s.user_id = ?
                            """,
                            Long.class,
                            handed.getKey(),
                            handed.getValue()))
                    .as("넘겨받은 일정마다 넘김 기록 한 줄: " + handed.getKey())
                    .isEqualTo(1L);
            JsonNode history = ok(send(
                    handed.getValue(), HttpMethod.GET, "/v1/schedules/" + handed.getKey() + "/edit-history", null));
            assertThat(history.toString()).as("앱의 수정 기록에는 넘김이 보이지 않는다").doesNotContain("HANDED_OVER");
        }
        UUID handedSchedule = managers.keySet().iterator().next();
        JsonNode row = rowOf(
                ok(send(managers.get(handedSchedule), HttpMethod.GET, "/v1/teams/" + CAFE + "/schedules", null)),
                handedSchedule.toString());
        assertThat(row.path("handedOver").asBoolean())
                .as("넘겨받은 일정은 " + "넘김으로 보인다")
                .isTrue();
        theWorldHolds("넘기기·나가기 뒤");

        // ---- 5. 내보내기 · 차단 · 나가기 · 다시 들어오기.
        kickTeamMember.kick(MINJI, CAFE, DOYUN);
        assertThat(memberRow(CAFE, DOYUN)).containsEntry("left_reason", "KICKED");
        blockedPairTeams.part(MINJI, SEOYEON, Set.of(CAFE), Set.of());
        assertThat(memberRow(CAFE, SEOYEON)).containsEntry("left_reason", "BLOCKED");
        leaveTeam.leave(JUNHO, CAFE, Map.of());
        assertThat(memberRow(CAFE, JUNHO)).containsEntry("left_reason", "LEFT");
        assertThat(rosterReason(JUNHO)).as("근무표에서 빠진 뒤 모임을 떠났다 — 이제 탈퇴한 멤버").isEqualTo("TEAM_LEFT");
        JoinedTeam joined = joinTeam.join(JUNHO, InviteKey.token("fx-token-1"));
        acceptJoinRequest.accept(MINJI, CAFE, joined.requestId());
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM team_members WHERE team_id = ? AND user_id = ?", Long.class, CAFE, JUNHO))
                .as("다시 들어오면 그 줄을 되살린다")
                .isEqualTo(1L);
        assertThat(memberRow(CAFE, JUNHO)).containsEntry("left", false).containsEntry("left_reason", null);
        assertThat(rosterReason(JUNHO))
                .as("다시 들어와도 그 근무표에는 탈퇴한 멤버로 남는다(지금과 같다)")
                .isEqualTo("TEAM_LEFT");
        assertThat(myTeams(JUNHO)).contains(CAFE.toString());
        assertThat(myTeams(DOYUN)).doesNotContain(CAFE.toString());
        theWorldHolds("내보내기·차단·다시 들어오기 뒤");

        // ---- 6. 모임 일정 만들기(누구에게 줄) · 참여 신청 · 신청 받기.
        JsonNode created = ok(send(
                MINJI,
                HttpMethod.POST,
                "/v1/teams/" + CAFE + "/schedules",
                "{\"title\":\"새 회의\",\"startAt\":\"" + TODAY.plusDays(12) + "T10:00:00+09:00\",\"endAt\":\""
                        + TODAY.plusDays(12) + "T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\","
                        + "\"categoryType\":\"PLAIN\",\"audience\":\"SELECTED\",\"targetUserIds\":[\"" + JUNHO + "\"],"
                        + "\"applyOpen\":true}"));
        String meeting = created.get("id").asText();
        assertThat(jdbc.queryForMap(
                        """
                        SELECT t.team_id::text AS team, t.kind, t.participants_can_edit AS can_edit, i.scope
                          FROM team_schedules t JOIN team_schedule_invites i ON i.schedule_id = t.schedule_id
                         WHERE t.schedule_id = ?::uuid
                        """,
                        meeting))
                .containsEntry("team", CAFE.toString())
                .containsEntry("kind", "PLAIN")
                .containsEntry("can_edit", false)
                .containsEntry("scope", "SELECTED_OPEN");
        JoinedTeam back = joinTeam.join(JISU, InviteKey.token("fx-token-1"));
        acceptJoinRequest.accept(MINJI, CAFE, back.requestId());
        ok(send(JISU, HttpMethod.POST, "/v1/schedules/" + meeting + "/team/apply", null));
        ok(send(MINJI, HttpMethod.POST, "/v1/schedules/" + meeting + "/team/applications/" + JISU + "/accept", null));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_members WHERE schedule_id = ?::uuid AND user_id = ?",
                        Long.class,
                        meeting,
                        JISU))
                .isEqualTo(1L);
        assertThat(rowOf(ok(send(JISU, HttpMethod.GET, "/v1/teams/" + CAFE + "/schedules", null)), meeting))
                .isNotNull();
        theWorldHolds("모임 일정 만들기·신청 뒤");

        // ---- 7. 계정 파기 뒤 모임 일정·투표가 남고 남의 참여 기록이 남는다.
        String shared = "5c000000-0000-4000-8000-0000000004f1";
        String alone = "5c000000-0000-4000-8000-0000000004f2";
        String poll = "9a000000-0000-4000-8000-0000000000f1";
        for (String scheduleId : List.of(shared, alone)) {
            jdbc.update(
                    """
                    INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day,
                                           recurrence_rule, version, created_at, updated_at)
                    SELECT ?::uuid, ?, title_enc, start_at, end_at, timezone, all_day, recurrence_rule, 0, now(),
                           now()
                      FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000402'
                    """,
                    scheduleId,
                    PENDING_WITHDRAWAL);
            jdbc.update(
                    "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?::uuid, ?, 'PLAIN', FALSE)",
                    scheduleId,
                    CAFE);
            jdbc.update("INSERT INTO team_schedule_invites (schedule_id, scope) VALUES (?::uuid, 'ALL')", scheduleId);
        }
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?::uuid, ?, 'EDITOR', now())",
                shared,
                MINJI);
        jdbc.update(
                """
                INSERT INTO team_time_polls (id, team_id, created_by, title_enc, category_type, audience, apply_open, unit,
                                             date_mode, range_start, range_end, duration_days, timezone, deadline_at, status,
                                             close_reason, closed_at, created_at, updated_at)
                SELECT ?::uuid, team_id, ?, title_enc, category_type, audience, apply_open, unit, date_mode, range_start,
                       range_end, duration_days, timezone, deadline_at, 'CANCELED', 'EARLY', now(), now(), now()
                  FROM team_time_polls WHERE id = '9a000000-0000-4000-8000-000000000002'
                """,
                poll,
                PENDING_WITHDRAWAL);
        jdbc.update(
                """
                INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer, answered_at)
                VALUES (?::uuid, ?, 'CREATED', 'AVAILABLE', now()), (?::uuid, ?, 'ASKED', 'AVAILABLE', now())
                """,
                poll,
                PENDING_WITHDRAWAL,
                poll,
                MINJI);
        theWorldHolds("파기할 사람의 모임 일정·투표를 넣은 뒤");

        assertThat(withdrawnUserPurger.purge(PENDING_WITHDRAWAL, Instant.now())).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Long.class, PENDING_WITHDRAWAL))
                .isZero();
        assertThat(jdbc.queryForMap(
                        """
                        SELECT s.user_id::text AS owner, s.deleted_at IS NULL AS alive,
                               (SELECT COUNT(*) FROM schedule_edit_history h
                                 WHERE h.schedule_id = s.id AND h.kind = 'HANDED_OVER' AND h.editor_id = s.user_id) AS handovers
                          FROM schedules s WHERE s.id = ?::uuid
                        """,
                        shared))
                .as("참여자가 있으면 가장 먼저 참여한 사람에게 넘긴다")
                .containsEntry("owner", MINJI.toString())
                .containsEntry("alive", true)
                .containsEntry("handovers", 1L);
        assertThat(jdbc.queryForMap(
                        "SELECT user_id, deleted_via FROM schedules s WHERE s.id = ?::uuid AND deleted_at IS NOT NULL",
                        alone))
                .as("넘길 사람이 없으면 지움 표시로 남기고 주인을 비운다")
                .containsEntry("user_id", null)
                .containsEntry("deleted_via", "TEAM");
        assertThat(jdbc.queryForMap(
                        """
                        SELECT p.created_by,
                               (SELECT COUNT(*) FROM team_time_poll_members m WHERE m.poll_id = p.id) AS members
                          FROM team_time_polls p WHERE p.id = ?::uuid
                        """,
                        poll))
                .as("투표는 남고 만든 사람만 비고 남의 답은 남는다")
                .containsEntry("created_by", null)
                .containsEntry("members", 1L);
        ok(send(MINJI, HttpMethod.GET, "/v1/schedules/" + shared, null));
        theWorldHolds("계정 파기 뒤");
    }

    private List<String> myTeams(UUID user) throws Exception {
        List<String> ids = new ArrayList<>();
        ok(send(user, HttpMethod.GET, "/v1/teams", null))
                .get("teams")
                .forEach(team -> ids.add(team.get("id").asText()));
        return ids;
    }

    private String range(UUID user, int fromDays, int toDays) throws Exception {
        String from = TODAY.plusDays(fromDays)
                .atStartOfDay(ProdShapeWorld.SEOUL)
                .toInstant()
                .toString();
        String to = TODAY.plusDays(toDays)
                .atStartOfDay(ProdShapeWorld.SEOUL)
                .toInstant()
                .toString();
        return ok(send(user, HttpMethod.GET, "/v1/schedules/range?from=" + from + "&to=" + to, null))
                .toString();
    }

    private List<String> owners(UUID team) {
        return jdbc.queryForList(
                "SELECT user_id::text FROM team_members WHERE team_id = ? AND role = 'OWNER' AND left_at IS NULL",
                String.class,
                team);
    }

    private Map<String, Object> memberRow(UUID team, UUID user) {
        return jdbc.queryForMap(
                "SELECT left_at IS NOT NULL AS left, left_reason FROM team_members WHERE team_id = ? AND user_id = ?",
                team,
                user);
    }

    /** 근무표(0f..01) 멤버 줄의 빠진 까닭 — 저장소가 읽는 것과 같은 조건(RosterRows.MEMBER_LEFT_REASON). */
    private String rosterReason(UUID user) {
        return jdbc.queryForObject(
                """
                SELECT CASE WHEN m.removed_at IS NULL THEN NULL
                            WHEN EXISTS (SELECT 1 FROM team_members tm
                                          WHERE tm.team_id = r.team_id AND tm.user_id = ma.user_id AND tm.left_at IS NULL
                                            AND tm.joined_at <= m.removed_at) THEN 'REMOVED'
                            ELSE 'TEAM_LEFT' END
                  FROM roster_members m JOIN rosters r ON r.id = m.roster_id
                  JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                 WHERE m.roster_id = ?::uuid AND ma.user_id = ?
                """,
                String.class,
                CAFE_ROSTER,
                user);
    }

    /** 응답 어디든 그 id를 가진 객체. */
    private static JsonNode rowOf(JsonNode root, String id) {
        if (root.isObject() && id.equals(root.path("id").asText())) {
            return root;
        }
        for (JsonNode child : root) {
            JsonNode found = rowOf(child, id);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void theWorldHolds(String when) {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).as(when + ": 점검 조회문").isEmpty();
    }

    private JsonNode ok(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getStatusCode() + " " + response.getBody())
                .isTrue();
        return response.getBody() == null || response.getBody().isBlank()
                ? json.createObjectNode()
                : json.readTree(response.getBody());
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokens.issueAccessToken(user).value());
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private static UUID id(String value) {
        return UUID.fromString(value);
    }
}
