package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.team.AdminTeamDetail;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamSummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** 운영 콘솔의 모임 — 이름은 가리고 원문은 따로, 숨기기·풀기는 한 번만, 찾기는 모임 id·모임장 id로만. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcAdminTeamRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-10-08T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private JdbcAdminTeamRepository repository;
    private UUID owner;
    private UUID member;
    private UUID team;

    @BeforeEach
    void setUp() {
        repository = new JdbcAdminTeamRepository(new NamedParameterJdbcTemplate(jdbc), cipher);
        owner = user();
        member = user();
        team = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO teams (id, name_enc, description_enc, color, created_at, updated_at)
                VALUES (?, ?, ?, '#6366F2', now(), now())
                """,
                team,
                cipher.seal("주말 등산 모임 이름이 깁니다"),
                cipher.seal("매주 토요일"));
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'OWNER', now())",
                team,
                owner);
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'MEMBER', now())",
                team,
                member);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM reports WHERE team_id = ?", team);
        TeamCleanup.delete(jdbc, "id = ?", team);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, member);
    }

    @Test
    void masksTheNameButKeepsTheOriginalBehindItsOwnRead() {
        AdminTeamDetail detail = repository.detail(team, NOW).orElseThrow();

        assertThat(detail.maskedName()).isEqualTo("●●●●●●●●");
        assertThat(detail.ownerId()).isEqualTo(owner);
        assertThat(detail.memberCount()).isEqualTo(2);
        assertThat(detail.hasDescription()).isTrue();
        assertThat(repository.original(team).orElseThrow().name()).isEqualTo("주말 등산 모임 이름이 깁니다");
    }

    @Test
    void hidesAndUnhidesOnlyOnce() {
        assertThat(repository.hide(team, NOW)).get().satisfies(hidden -> {
            assertThat(hidden.ownerId()).isEqualTo(owner);
            assertThat(hidden.name()).isEqualTo("주말 등산 모임 이름이 깁니다");
        });
        assertThat(repository.hide(team, NOW)).isEmpty();
        assertThat(repository.detail(team, NOW).orElseThrow().hiddenAt()).isEqualTo(NOW);
        assertThat(repository
                        .find(null, null, true, NOW, new PageRequest(0, 20))
                        .content())
                .extracting(AdminTeamSummary::id)
                .contains(team);

        assertThat(repository.unhide(team, NOW)).isPresent();
        assertThat(repository.unhide(team, NOW)).isEmpty();
        assertThat(repository.unhide(UUID.randomUUID(), NOW)).isEmpty();
    }

    @Test
    void treatsADeletedTeamAsGone() {
        jdbc.update(
                """
                UPDATE teams SET status = 'PENDING_DELETE', delete_requested_at = now() - interval '8 days',
                                 deleted_at = now(), name_enc = NULL, description_enc = NULL
                 WHERE id = ?
                """,
                team);

        assertThat(repository.exists(team)).isFalse();
        assertThat(repository.detail(team, NOW)).isEmpty();
        assertThat(repository.original(team)).isEmpty();
        assertThat(repository.hide(team, NOW)).isEmpty();
        assertThat(repository
                        .find(team, null, false, NOW, new PageRequest(0, 20))
                        .content())
                .isEmpty();
    }

    @Test
    void findsByOwnerAndCountsReportsAgainstTheTeam() {
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, team_id, reason, created_at)
                VALUES (?, ?, 'TEAM', ?, ?, ?, 'SPAM', now())
                """,
                UUID.randomUUID(),
                member,
                team,
                owner,
                team);

        assertThat(repository
                        .find(null, owner, false, NOW, new PageRequest(0, 20))
                        .content())
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.id()).isEqualTo(team);
                    assertThat(row.reportCount()).isEqualTo(1);
                    assertThat(row.memberCount()).isEqualTo(2);
                });
        assertThat(repository
                        .find(null, member, false, NOW, new PageRequest(0, 20))
                        .content())
                .as("멤버로는 찾지 않는다 — 모임장 id다")
                .isEmpty();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "운영-" + id);
        return id;
    }
}
