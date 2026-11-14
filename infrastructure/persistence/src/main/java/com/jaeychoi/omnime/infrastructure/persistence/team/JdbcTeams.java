package com.jaeychoi.omnime.infrastructure.persistence.team;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.LockedTeam;
import com.jaeychoi.omnime.domain.team.LockedUser;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamLeaveReason;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamOverview;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.TeamStatus;
import com.jaeychoi.omnime.domain.team.TeamVisibility;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.invite.InviteSecrets;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 모임 저장소. <b>보이지 않는 모임(지움 표시 {@code deleted_at}·운영자 숨김 {@code moderated_hidden_at})은 없는 모임이다</b> — 조회·잠금·초대
 * 찾기·내 모임·모임 수·정기 작업 어디에도 걸리지 않는다({@link VisibleTeams}). 정리 작업만 숨긴 삭제 대기 모임도 집는다({@link #purgeDue}·
 * {@link #lockedIfFreeEvenIfHidden}). 숨기고 푸는 일은 운영 콘솔의 어댑터가 한다.
 *
 * <p><b>지우지 않는다</b>(재설계 PR-D). 멤버 줄은 빠진 때·까닭을 적고(다시 들어오면 그 줄을 되살린다), 모임은 정리 작업이 지움 표시로 남긴다.
 * 멤버를 읽는 곳은 모두 남은 줄({@code left_at IS NULL})만 본다.
 *
 * <p>SQL로 쓴다 — 잠금이 {@code @Version}을 올리지 않는 {@code SELECT … FOR UPDATE}와 사용자 단위 advisory 잠금이어야
 * 하고, 다섯 표를 한 트랜잭션에서 오간다. 일정 초대 링크({@code JdbcShareLinks})와 같은 방식이다.
 *
 * <p><b>잠금 순서는 사용자(id 차례) → 모임이다.</b> 사용자 잠금은 {@code pg_advisory_xact_lock(hashtext('team-user:'||id))}로
 * 트랜잭션이 끝나면 풀린다. 모임 행은 그다음에 잠그고, 잠근 뒤에 모임을 다시 읽는다.
 *
 * <p>이름·설명·초대 토큰·코드는 잠가 둔다. 토큰은 SHA-256 해시로, 코드는 HMAC으로 찾는다(열쇠는 도메인이 만들어 넘긴다).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcTeams implements Teams {

    /** 내 모임 수 — 진행·끝난 모임의 멤버 줄 + 진행 중인 모임에 남긴 기다리는 신청. 삭제 대기는 세지 않는다. */
    private static final String TEAM_COUNT =
            "SELECT (SELECT COUNT(*) FROM team_members m JOIN teams t ON t.id = m.team_id"
                    + " WHERE m.user_id = :userId AND m.left_at IS NULL AND t.status IN ('ACTIVE', 'ARCHIVED') AND "
                    + VisibleTeams.visible("t")
                    + ") + (SELECT COUNT(*) FROM team_join_requests r JOIN teams t ON t.id = r.team_id"
                    + " WHERE r.user_id = :userId AND r.status = 'PENDING' AND t.status = 'ACTIVE' AND "
                    + VisibleTeams.visible("t")
                    + ")";

    private static final String VISIBLE_T = VisibleTeams.visible("t");

    /** 모임과 모임장·멤버 수(남은 줄만). */
    private static final String OVERVIEW =
            """
            SELECT t.*,
                   (SELECT m.user_id FROM team_members m
                     WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL) AS owner_id,
                   (SELECT COUNT(*) FROM team_members m WHERE m.team_id = t.id AND m.left_at IS NULL) AS member_count
              FROM teams t
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    @Override
    public Optional<TeamState> read(UUID teamId) {
        return findTeam(teamId, false).map(team -> new State(team));
    }

    @Override
    public Optional<TeamInvite> findInviteByTokenHash(byte[] tokenHash) {
        return jdbc
                .query(
                        "SELECT i.* FROM team_invites i JOIN teams t ON t.id = i.team_id WHERE i.token_hash = :hash AND "
                                + VISIBLE_T,
                        new MapSqlParameterSource("hash", tokenHash),
                        (rs, rowNum) -> inviteRow(rs))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<TeamInvite> findInviteByCodeDigest(byte[] codeDigest) {
        return jdbc
                .query(
                        "SELECT i.* FROM team_invites i JOIN teams t ON t.id = i.team_id WHERE i.code_hash = :hash AND "
                                + VISIBLE_T,
                        new MapSqlParameterSource("hash", codeDigest),
                        (rs, rowNum) -> inviteRow(rs))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<TeamJoinRequest> findRequest(UUID requestId) {
        return jdbc
                .query(
                        "SELECT * FROM team_join_requests WHERE id = :id",
                        new MapSqlParameterSource("id", requestId),
                        (rs, rowNum) -> requestRow(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<TeamState> teamsOf(UUID userId) {
        return jdbc
                .query(
                        "SELECT t.* FROM teams t JOIN team_members m ON m.team_id = t.id"
                                + " WHERE m.user_id = :userId AND m.left_at IS NULL AND " + VISIBLE_T
                                + " ORDER BY m.joined_at, t.id",
                        new MapSqlParameterSource("userId", userId),
                        (rs, rowNum) -> teamRow(rs))
                .stream()
                .map(team -> (TeamState) new State(team))
                .toList();
    }

    @Override
    public List<TeamJoinRequest> pendingRequestsBy(UUID userId) {
        return jdbc.query(
                "SELECT r.* FROM team_join_requests r JOIN teams t ON t.id = r.team_id"
                        + " WHERE r.user_id = :userId AND r.status = 'PENDING' AND " + VISIBLE_T
                        + " ORDER BY r.created_at, r.id",
                new MapSqlParameterSource("userId", userId),
                (rs, rowNum) -> requestRow(rs));
    }

    @Override
    public List<TeamOverview> overviewsOf(Collection<UUID> teamIds) {
        if (teamIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                OVERVIEW + " WHERE t.id IN (:ids) AND " + VISIBLE_T,
                new MapSqlParameterSource("ids", Set.copyOf(teamIds)),
                (rs, rowNum) ->
                        new TeamOverview(teamRow(rs), rs.getObject("owner_id", UUID.class), rs.getInt("member_count")));
    }

    @Override
    public List<TeamOverview> hiddenOwnedBy(UUID userId) {
        return jdbc.query(
                OVERVIEW
                        + " JOIN team_members o ON o.team_id = t.id AND o.user_id = :userId AND o.role = 'OWNER'"
                        + " AND o.left_at IS NULL"
                        + " WHERE t.deleted_at IS NULL AND t.moderated_hidden_at IS NOT NULL ORDER BY o.joined_at, t.id",
                new MapSqlParameterSource("userId", userId),
                (rs, rowNum) ->
                        new TeamOverview(teamRow(rs), rs.getObject("owner_id", UUID.class), rs.getInt("member_count")));
    }

    @Override
    public int teamCountOf(UUID userId) {
        return countTeamsOf(userId);
    }

    @Override
    public List<UUID> endingNoticeDue(Instant now, Duration lead, int limit) {
        return jdbc.queryForList(
                "SELECT t.id FROM teams t WHERE t.status = 'ACTIVE' AND t.ends_at > :now AND t.ends_at <= :until AND "
                        + VISIBLE_T
                        + " AND t.ending_noticed_for IS DISTINCT FROM t.ends_at ORDER BY t.ends_at, t.id LIMIT :limit",
                new MapSqlParameterSource("now", at(now))
                        .addValue("until", at(now.plus(lead)))
                        .addValue("limit", limit),
                UUID.class);
    }

    @Override
    public List<UUID> endDue(Instant now, int limit) {
        return jdbc.queryForList(
                "SELECT t.id FROM teams t WHERE t.status = 'ACTIVE' AND t.ends_at <= :now AND " + VISIBLE_T
                        + " ORDER BY t.ends_at, t.id LIMIT :limit",
                new MapSqlParameterSource("now", at(now)).addValue("limit", limit),
                UUID.class);
    }

    /** 보이는 모임 조건을 쓰지 않는다 — 운영자가 숨긴 삭제 대기 모임도 정리한다(설계 8절). 지운 모임만 뺀다. */
    @Override
    public List<UUID> purgeDue(Instant now, int limit) {
        return jdbc.queryForList(
                """
                SELECT id FROM teams
                 WHERE status = 'PENDING_DELETE' AND deleted_at IS NULL AND delete_requested_at <= :cutoff
                 ORDER BY delete_requested_at, id
                 LIMIT :limit
                """,
                new MapSqlParameterSource("cutoff", at(now.minus(Team.RESTORE_WINDOW))).addValue("limit", limit),
                UUID.class);
    }

    @Override
    public <T> T lockedUser(UUID userId, Function<LockedUser, T> work) {
        return transactions.execute(status -> {
            lockUser(userId);
            return work.apply(new LockedUser() {
                @Override
                public UUID userId() {
                    return userId;
                }

                @Override
                public int teamCount() {
                    return countTeamsOf(userId);
                }

                @Override
                public boolean inviteCodeTaken(byte[] codeDigest) {
                    return codeTaken(codeDigest);
                }

                @Override
                public void insertTeam(Team team, TeamMember owner, TeamInvite invite, InviteSecrets secrets) {
                    jdbc.update(
                            """
                            INSERT INTO teams
                                (id, name_enc, description_enc, image_asset_id, color, visibility, join_policy,
                                 ends_at, end_policy, status, archived_at, delete_requested_at,
                                 created_at, updated_at, version)
                            VALUES (:id, :name, :description, :imageAssetId, :color, :visibility, :joinPolicy,
                                    :endsAt, :endPolicy, :status, :archivedAt, :deleteRequestedAt,
                                    :createdAt, :updatedAt, :version)
                            """,
                            teamParameters(team));
                    insertMember(owner);
                    upsertInvite(invite, secrets);
                }
            });
        });
    }

    @Override
    public <T> Optional<T> locked(UUID teamId, Collection<UUID> userIds, Function<LockedTeam, T> work) {
        return transactions.execute(status -> {
            Set<UUID> users = new TreeSet<>(userIds);
            users.forEach(this::lockUser);
            Optional<Team> team = findTeam(teamId, true);
            return team.map(found -> work.apply(new Locked(found, users)));
        });
    }

    @Override
    public <T> Optional<T> lockedIfFree(UUID teamId, Function<LockedTeam, T> work) {
        return lockedIfFreeWhere(teamId, VISIBLE_T, work);
    }

    @Override
    public <T> Optional<T> lockedIfFreeEvenIfHidden(UUID teamId, Function<LockedTeam, T> work) {
        return lockedIfFreeWhere(teamId, "t.deleted_at IS NULL", work);
    }

    /** 남이 잡은 행은 기다리지 않고 건너뛴다 — 정기 작업이 여러 대에서 같은 모임을 함께 집어도 줄 서지 않는다. */
    private <T> Optional<T> lockedIfFreeWhere(UUID teamId, String condition, Function<LockedTeam, T> work) {
        return transactions.execute(status -> jdbc
                .query(
                        "SELECT * FROM teams t WHERE t.id = :id AND " + condition + " FOR UPDATE SKIP LOCKED",
                        new MapSqlParameterSource("id", teamId),
                        (rs, rowNum) -> teamRow(rs))
                .stream()
                .findFirst()
                .map(found -> work.apply(new Locked(found, Set.of()))));
    }

    private void lockUser(UUID userId) {
        jdbc.query(
                "SELECT pg_advisory_xact_lock(hashtext('team-user:' || CAST(:userId AS text)))",
                new MapSqlParameterSource("userId", userId),
                rs -> {});
    }

    private Optional<Team> findTeam(UUID teamId, boolean forUpdate) {
        return jdbc
                .query(
                        "SELECT * FROM teams t WHERE t.id = :id AND " + VISIBLE_T + (forUpdate ? " FOR UPDATE" : ""),
                        new MapSqlParameterSource("id", teamId),
                        (rs, rowNum) -> teamRow(rs))
                .stream()
                .findFirst();
    }

    private int countTeamsOf(UUID userId) {
        return jdbc.queryForObject(TEAM_COUNT, new MapSqlParameterSource("userId", userId), Integer.class);
    }

    private boolean codeTaken(byte[] codeDigest) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM team_invites WHERE code_hash = :hash)",
                new MapSqlParameterSource("hash", codeDigest),
                Boolean.class));
    }

    /** 떠난 줄이 있으면 그 줄을 되살린다(들어온 때·회차를 새로) — 지난 참여 기간을 읽는 기능이 없어 이력은 두지 않는다(설계 6절). */
    private void insertMember(TeamMember member) {
        int written = jdbc.update(
                """
                INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation)
                VALUES (:teamId, :userId, :role, :joinedAt, :generation)
                ON CONFLICT (team_id, user_id) DO UPDATE SET
                    role = EXCLUDED.role, joined_at = EXCLUDED.joined_at, joined_generation = EXCLUDED.joined_generation,
                    left_at = NULL, left_reason = NULL
                 WHERE team_members.left_at IS NOT NULL
                """,
                new MapSqlParameterSource("teamId", member.teamId())
                        .addValue("userId", member.userId())
                        .addValue("role", member.role().name())
                        .addValue("joinedAt", at(member.joinedAt()))
                        .addValue("generation", member.joinedGeneration()));
        if (written == 0) {
            throw new IllegalStateException("already a member: " + member.userId());
        }
    }

    /**
     * 모임마다 한 행 — 있으면 같은 행의 토큰·코드·회차·기간을 바꾼다. 회차가 바뀌면 바뀌기 직전 회차(발급자·발급 때·거둔 때)를
     * {@code team_invite_history}에 먼저 쌓는다 — 거절 기록·신청이 회차 번호를 계속 가리킨다(설계 6절).
     */
    private void upsertInvite(TeamInvite invite, InviteSecrets secrets) {
        jdbc.update(
                """
                INSERT INTO team_invite_history (team_id, generation, issued_by, issued_at, revoked_at)
                SELECT team_id, generation, issued_by, issued_at, revoked_at FROM team_invites
                 WHERE team_id = :teamId AND generation <> :generation
                ON CONFLICT (team_id, generation) DO NOTHING
                """,
                new MapSqlParameterSource("teamId", invite.teamId()).addValue("generation", invite.generation()));
        jdbc.update(
                """
                INSERT INTO team_invites
                    (team_id, generation, token_hash, token_enc, code_hash, code_enc,
                     issued_by, issued_at, expires_at, revoked_at)
                VALUES (:teamId, :generation, :tokenHash, :tokenEnc, :codeHash, :codeEnc,
                        :issuedBy, :issuedAt, :expiresAt, :revokedAt)
                ON CONFLICT (team_id) DO UPDATE SET
                    generation = EXCLUDED.generation,
                    token_hash = EXCLUDED.token_hash,
                    token_enc  = EXCLUDED.token_enc,
                    code_hash  = EXCLUDED.code_hash,
                    code_enc   = EXCLUDED.code_enc,
                    issued_by  = EXCLUDED.issued_by,
                    issued_at  = EXCLUDED.issued_at,
                    expires_at = EXCLUDED.expires_at,
                    revoked_at = EXCLUDED.revoked_at
                """,
                new MapSqlParameterSource("teamId", invite.teamId())
                        .addValue("generation", invite.generation())
                        .addValue("tokenHash", secrets.tokenHash())
                        .addValue("tokenEnc", cipher.seal(secrets.token().value()))
                        .addValue("codeHash", secrets.codeDigest())
                        .addValue("codeEnc", cipher.seal(secrets.code().value()))
                        .addValue("issuedBy", invite.issuedBy())
                        .addValue("issuedAt", at(invite.issuedAt()))
                        .addValue("expiresAt", at(invite.expiresAt()))
                        .addValue("revokedAt", atOrNull(invite.revokedAt())));
    }

    private MapSqlParameterSource teamParameters(Team team) {
        return new MapSqlParameterSource("id", team.id())
                .addValue("name", cipher.seal(team.name()))
                .addValue("description", cipher.seal(team.description()))
                .addValue("imageAssetId", team.imageAssetId())
                .addValue("color", team.color())
                .addValue("visibility", team.visibility().name())
                .addValue("joinPolicy", team.joinPolicy().name())
                .addValue("endsAt", atOrNull(team.endsAt()))
                .addValue(
                        "endPolicy",
                        team.endPolicy() == null ? null : team.endPolicy().name())
                .addValue("status", team.status().name())
                .addValue("archivedAt", atOrNull(team.archivedAt()))
                .addValue("deleteRequestedAt", atOrNull(team.deleteRequestedAt()))
                .addValue("createdAt", at(team.createdAt()))
                .addValue("updatedAt", at(team.updatedAt()))
                .addValue("version", team.version());
    }

    /** 모임 하나를 읽는 창. 잠그지 않은 읽기에서는 부를 때마다 지금 값을 본다. */
    private class State implements TeamState {

        protected Team team;

        State(Team team) {
            this.team = team;
        }

        @Override
        public Team team() {
            return team;
        }

        protected MapSqlParameterSource params() {
            return new MapSqlParameterSource("teamId", team.id());
        }

        @Override
        public UUID ownerId() {
            return jdbc.queryForObject(
                    "SELECT user_id FROM team_members WHERE team_id = :teamId AND role = 'OWNER' AND left_at IS NULL",
                    params(),
                    UUID.class);
        }

        @Override
        public Optional<TeamRole> roleOf(UUID userId) {
            return jdbc
                    .queryForList(
                            "SELECT role FROM team_members WHERE team_id = :teamId AND user_id = :userId AND left_at IS NULL",
                            params().addValue("userId", userId),
                            String.class)
                    .stream()
                    .findFirst()
                    .map(TeamRole::valueOf);
        }

        @Override
        public int memberCount() {
            return jdbc.queryForObject(
                    "SELECT COUNT(*) FROM team_members WHERE team_id = :teamId AND left_at IS NULL",
                    params(),
                    Integer.class);
        }

        @Override
        public List<TeamMember> members() {
            return jdbc.query(
                    """
                    SELECT * FROM team_members WHERE team_id = :teamId AND left_at IS NULL
                     ORDER BY (role = 'OWNER') DESC, joined_at, user_id
                    """,
                    params(),
                    (rs, rowNum) -> new TeamMember(
                            rs.getObject("team_id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            TeamRole.valueOf(rs.getString("role")),
                            instant(rs, "joined_at"),
                            rs.getObject("joined_generation", Integer.class)));
        }

        @Override
        public Optional<TeamInvite> invite() {
            return jdbc
                    .query(
                            "SELECT * FROM team_invites WHERE team_id = :teamId",
                            params(),
                            (rs, rowNum) -> inviteRow(rs))
                    .stream()
                    .findFirst();
        }

        @Override
        public Optional<IssuedTeamInvite> revealInvite() {
            return jdbc
                    .query(
                            "SELECT * FROM team_invites WHERE team_id = :teamId",
                            params(),
                            (rs, rowNum) -> new IssuedTeamInvite(
                                    inviteRow(rs),
                                    cipher.open(rs.getBytes("token_enc")),
                                    cipher.open(rs.getBytes("code_enc"))))
                    .stream()
                    .findFirst();
        }

        @Override
        public int joinedWith(int generation) {
            return jdbc.queryForObject(
                    "SELECT COUNT(*) FROM team_members"
                            + " WHERE team_id = :teamId AND joined_generation = :generation AND left_at IS NULL",
                    params().addValue("generation", generation),
                    Integer.class);
        }

        @Override
        public boolean denied(UUID userId, int generation) {
            return Boolean.TRUE.equals(jdbc.queryForObject(
                    """
                    SELECT EXISTS (SELECT 1 FROM team_invite_denials
                                    WHERE team_id = :teamId AND user_id = :userId AND generation = :generation)
                    """,
                    params().addValue("userId", userId).addValue("generation", generation),
                    Boolean.class));
        }

        @Override
        public Optional<TeamJoinRequest> pendingRequestOf(UUID userId) {
            return jdbc
                    .query(
                            """
                            SELECT * FROM team_join_requests
                             WHERE team_id = :teamId AND user_id = :userId AND status = 'PENDING'
                            """,
                            params().addValue("userId", userId),
                            (rs, rowNum) -> requestRow(rs))
                    .stream()
                    .findFirst();
        }

        @Override
        public List<TeamJoinRequest> pendingRequests() {
            return jdbc.query(
                    """
                    SELECT * FROM team_join_requests WHERE team_id = :teamId AND status = 'PENDING'
                     ORDER BY created_at, id
                    """,
                    params(),
                    (rs, rowNum) -> requestRow(rs));
        }

        @Override
        public Optional<TeamJoinRequest> request(UUID requestId) {
            return jdbc
                    .query(
                            "SELECT * FROM team_join_requests WHERE id = :id AND team_id = :teamId",
                            params().addValue("id", requestId),
                            (rs, rowNum) -> requestRow(rs))
                    .stream()
                    .findFirst();
        }

        @Override
        public int teamCountOf(UUID userId) {
            return countTeamsOf(userId);
        }
    }

    /** 잠근 모임. 이 객체의 조회와 쓰기는 모두 {@link #locked}의 트랜잭션 안에서 돈다. */
    private final class Locked extends State implements LockedTeam {

        private final Set<UUID> lockedUsers;

        Locked(Team team, Set<UUID> lockedUsers) {
            super(team);
            this.lockedUsers = lockedUsers;
        }

        /** 잠그지 않은 사람의 수로 막으면 동시에 두 곳에 들어가 한도를 넘는다 — 부르는 쪽의 실수를 여기서 드러낸다. */
        @Override
        public int teamCountOf(UUID userId) {
            if (!lockedUsers.contains(userId)) {
                throw new IllegalStateException("counted the teams of a user that is not locked: " + userId);
            }
            return super.teamCountOf(userId);
        }

        @Override
        public void save(Team changed) {
            jdbc.update(
                    """
                    UPDATE teams SET name_enc = :name, description_enc = :description,
                           image_asset_id = :imageAssetId, color = :color, visibility = :visibility,
                           join_policy = :joinPolicy, ends_at = :endsAt, end_policy = :endPolicy, status = :status,
                           archived_at = :archivedAt, delete_requested_at = :deleteRequestedAt,
                           updated_at = :updatedAt, version = :version
                     WHERE id = :id
                    """,
                    teamParameters(changed));
            this.team = changed;
        }

        @Override
        public void addMember(TeamMember member) {
            insertMember(member);
        }

        @Override
        public boolean removeMember(UUID userId, TeamLeaveReason reason, Instant now) {
            return jdbc.update(
                            """
                            UPDATE team_members SET left_at = :now, left_reason = :reason
                             WHERE team_id = :teamId AND user_id = :userId AND left_at IS NULL
                            """,
                            params().addValue("userId", userId)
                                    .addValue("reason", reason.name())
                                    .addValue("now", at(now)))
                    > 0;
        }

        @Override
        public void changeRole(UUID userId, TeamRole role) {
            jdbc.update(
                    "UPDATE team_members SET role = :role WHERE team_id = :teamId AND user_id = :userId AND left_at IS NULL",
                    params().addValue("userId", userId).addValue("role", role.name()));
        }

        @Override
        public void deny(UUID userId, int generation, InviteDenialReason reason, Instant now) {
            jdbc.update(
                    """
                    INSERT INTO team_invite_denials (team_id, user_id, generation, reason, created_at)
                    VALUES (:teamId, :userId, :generation, :reason, :now)
                    ON CONFLICT DO NOTHING
                    """,
                    params().addValue("userId", userId)
                            .addValue("generation", generation)
                            .addValue("reason", reason.name())
                            .addValue("now", at(now)));
        }

        @Override
        public void insertRequest(TeamJoinRequest request) {
            jdbc.update(
                    """
                    INSERT INTO team_join_requests
                        (id, team_id, user_id, invite_generation, status, created_at, decided_at, decided_by)
                    VALUES (:id, :teamId, :userId, :generation, :status, :createdAt, :decidedAt, :decidedBy)
                    """,
                    params().addValue("id", request.id())
                            .addValue("userId", request.userId())
                            .addValue("generation", request.inviteGeneration())
                            .addValue("status", request.status().name())
                            .addValue("createdAt", at(request.createdAt()))
                            .addValue("decidedAt", atOrNull(request.decidedAt()))
                            .addValue("decidedBy", request.decidedBy()));
        }

        @Override
        public boolean decide(UUID requestId, JoinRequestStatus status, UUID decidedBy, Instant now) {
            return jdbc.update(
                            """
                            UPDATE team_join_requests SET status = :status, decided_at = :now, decided_by = :by
                             WHERE id = :id AND team_id = :teamId AND status = 'PENDING'
                            """,
                            params().addValue("id", requestId)
                                    .addValue("status", status.name())
                                    .addValue("now", at(now))
                                    .addValue("by", decidedBy))
                    > 0;
        }

        @Override
        public int declinePendingRequests(UUID decidedBy, Instant now) {
            return jdbc.update(
                    """
                    UPDATE team_join_requests SET status = 'DECLINED', decided_at = :now, decided_by = :by
                     WHERE team_id = :teamId AND status = 'PENDING'
                    """,
                    params().addValue("now", at(now)).addValue("by", decidedBy));
        }

        @Override
        public void writeInvite(TeamInvite invite, InviteSecrets secrets) {
            upsertInvite(invite, secrets);
        }

        @Override
        public boolean revokeInvite(Instant now) {
            return jdbc.update(
                            "UPDATE team_invites SET revoked_at = :now WHERE team_id = :teamId AND revoked_at IS NULL",
                            params().addValue("now", at(now)))
                    > 0;
        }

        @Override
        public boolean inviteCodeTaken(byte[] codeDigest) {
            return codeTaken(codeDigest);
        }

        @Override
        public boolean markEndingNoticed(Instant endsAt) {
            return jdbc.update(
                            """
                            UPDATE teams SET ending_noticed_for = :endsAt
                             WHERE id = :teamId AND ending_noticed_for IS DISTINCT FROM :endsAt
                            """,
                            params().addValue("endsAt", at(endsAt)))
                    > 0;
        }

        /**
         * 지움 표시. 사용자가 쓴 글(이름·설명)과 사진을 비우고, 초대를 거두고 해시를 비운다. 근무표·근무 규칙 틀도 지움 표시한다 — 전에는 모임과
         * 함께 사라졌다(CASCADE). 근무표를 보는 정기 작업은 근무표의 지움 표시로 거른다.
         */
        @Override
        public void purge(Instant now) {
            MapSqlParameterSource params = params().addValue("now", at(now));
            jdbc.update(
                    """
                    UPDATE teams SET deleted_at = :now, name_enc = NULL, description_enc = NULL, image_asset_id = NULL,
                           updated_at = :now, version = version + 1
                     WHERE id = :teamId AND deleted_at IS NULL
                    """,
                    params);
            jdbc.update(
                    """
                    UPDATE team_invites SET revoked_at = COALESCE(revoked_at, :now), token_hash = NULL, code_hash = NULL
                     WHERE team_id = :teamId
                    """,
                    params);
            jdbc.update("UPDATE rosters SET deleted_at = :now WHERE team_id = :teamId AND deleted_at IS NULL", params);
            jdbc.update(
                    "UPDATE roster_templates SET deleted_at = :now WHERE team_id = :teamId AND deleted_at IS NULL",
                    params);
        }
    }

    private Team teamRow(ResultSet rs) throws SQLException {
        byte[] name = rs.getBytes("name_enc");
        byte[] description = rs.getBytes("description_enc");
        String endPolicy = rs.getString("end_policy");
        return new Team(
                rs.getObject("id", UUID.class),
                name == null ? null : cipher.open(name),
                description == null ? null : cipher.open(description),
                rs.getObject("image_asset_id", UUID.class),
                rs.getString("color"),
                TeamVisibility.valueOf(rs.getString("visibility")),
                JoinPolicy.valueOf(rs.getString("join_policy")),
                instant(rs, "ends_at"),
                endPolicy == null ? null : EndPolicy.valueOf(endPolicy),
                TeamStatus.valueOf(rs.getString("status")),
                instant(rs, "archived_at"),
                instant(rs, "delete_requested_at"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                rs.getLong("version"),
                instant(rs, "moderated_hidden_at"),
                instant(rs, "deleted_at"));
    }

    private static TeamInvite inviteRow(ResultSet rs) throws SQLException {
        return new TeamInvite(
                rs.getObject("team_id", UUID.class),
                rs.getInt("generation"),
                rs.getObject("issued_by", UUID.class),
                instant(rs, "issued_at"),
                instant(rs, "expires_at"),
                instant(rs, "revoked_at"));
    }

    private static TeamJoinRequest requestRow(ResultSet rs) throws SQLException {
        return new TeamJoinRequest(
                rs.getObject("id", UUID.class),
                rs.getObject("team_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getInt("invite_generation"),
                JoinRequestStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                instant(rs, "decided_at"),
                rs.getObject("decided_by", UUID.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static OffsetDateTime atOrNull(Instant instant) {
        return instant == null ? null : at(instant);
    }
}
