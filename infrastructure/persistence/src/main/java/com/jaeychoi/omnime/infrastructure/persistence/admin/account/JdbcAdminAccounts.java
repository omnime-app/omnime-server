package com.jaeychoi.omnime.infrastructure.persistence.admin.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.account.AdminAccount;
import com.jaeychoi.omnime.domain.admin.account.AdminAccounts;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 계정 화면의 어댑터(admins). <b>읽는 SQL 어디에도 password_hash가 없다</b> — 응답에 실릴 길을 처음부터 막는다.
 *
 * <p>JPA가 아니라 SQL인 이유: 잠근 뒤 다시 읽는 값이 영속성 컨텍스트의 옛 값이면 잠금이 소용없다. 문장마다 DB를 읽는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminAccounts implements AdminAccounts {

    private static final String COLUMNS = "SELECT id, email, role, status, last_signed_in_at, created_at FROM admins";

    private final NamedParameterJdbcTemplate jdbc;

    /** 계정 바꾸기 전체를 줄 세우는 자문 잠금(advisory lock) 하나. 계정 수가 적고 바꾸기는 사람이 손으로 누르는 속도라 한 줄이면 된다. */
    @Override
    public void lock() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("admin account lock needs a transaction");
        }
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext('admin-accounts'))", new MapSqlParameterSource(), rs -> null);
    }

    @Override
    public List<AdminAccount> list() {
        return jdbc.query(COLUMNS + " ORDER BY lower(email)", new MapSqlParameterSource(), (rs, i) -> row(rs));
    }

    @Override
    public Optional<AdminAccount> find(UUID id) {
        return jdbc.query(COLUMNS + " WHERE id = :id", new MapSqlParameterSource("id", id), (rs, i) -> row(rs)).stream()
                .findFirst();
    }

    @Override
    public int countActiveOwners() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM admins WHERE role = 'OWNER' AND status = 'ACTIVE'",
                new MapSqlParameterSource(),
                Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public boolean insert(Admin admin) {
        OffsetDateTime at = admin.createdAt().atOffset(ZoneOffset.UTC);
        try {
            jdbc.update(
                    """
                    INSERT INTO admins (id, email, password_hash, role, status, created_at, updated_at)
                    VALUES (:id, :email, :hash, :role, :status, :at, :at)
                    """,
                    new MapSqlParameterSource("id", admin.id())
                            .addValue("email", admin.email())
                            .addValue("hash", admin.passwordHash())
                            .addValue("role", admin.role().name())
                            .addValue("status", admin.status().name())
                            .addValue("at", at));
            return true;
        } catch (DuplicateKeyException sameEmail) {
            return false;
        }
    }

    @Override
    public void changeRole(UUID id, AdminRole role, Instant at) {
        jdbc.update(
                "UPDATE admins SET role = :role, updated_at = :at WHERE id = :id",
                new MapSqlParameterSource("id", id)
                        .addValue("role", role.name())
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public void changeStatus(UUID id, AdminStatus status, Instant at) {
        jdbc.update(
                "UPDATE admins SET status = :status, updated_at = :at WHERE id = :id",
                new MapSqlParameterSource("id", id)
                        .addValue("status", status.name())
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    private static AdminAccount row(ResultSet rs) throws SQLException {
        return new AdminAccount(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                AdminRole.valueOf(rs.getString("role")),
                AdminStatus.valueOf(rs.getString("status")),
                instant(rs.getObject("last_signed_in_at", OffsetDateTime.class)),
                instant(rs.getObject("created_at", OffsetDateTime.class)));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
