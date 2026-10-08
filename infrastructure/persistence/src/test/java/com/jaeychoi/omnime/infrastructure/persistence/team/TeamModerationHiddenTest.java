package com.jaeychoi.omnime.infrastructure.persistence.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.invite.InviteToken;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** 운영자가 숨긴 모임은 앱 쪽 저장소에서 없는 모임이다 — 조회·내 모임·모임 수·초대 찾기·정기 작업 어디에도 걸리지 않는다. 풀면 돌아온다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamModerationHiddenTest {

    private static final Instant NOW = Instant.parse("2026-10-08T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private JdbcTeams teams;
    private UUID owner;

    @BeforeEach
    void setUp() {
        teams = new JdbcTeams(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager), cipher);
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", owner, "숨김-" + owner);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM teams");
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    @Test
    void aHiddenTeamDisappearsFromEveryAppSideReadAndComesBack() {
        CreatedTeam created = new CreateTeam(
                        teams,
                        userId -> new TeamAllowance(3, 10),
                        TeamFixtures.DIGEST,
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        UUID teamId = created.team().id();
        String token =
                teams.read(teamId).orElseThrow().revealInvite().orElseThrow().token();
        jdbc.update(
                "UPDATE teams SET ends_at = ?, end_policy = 'ARCHIVE' WHERE id = ?",
                NOW.atOffset(ZoneOffset.UTC),
                teamId);

        jdbc.update("UPDATE teams SET moderated_hidden_at = now() WHERE id = ?", teamId);

        assertThat(teams.read(teamId)).isEmpty();
        assertThat(teams.teamsOf(owner)).isEmpty();
        assertThat(teams.teamCountOf(owner)).as("숨긴 모임은 모임 수에 들지 않는다").isZero();
        assertThat(teams.overviewsOf(List.of(teamId))).isEmpty();
        assertThat(teams.findInviteByTokenHash(new InviteToken(token).hash())).isEmpty();
        assertThat(teams.endDue(NOW.plusSeconds(60), 10)).as("숨긴 동안 정기 작업이 멈춘다").isEmpty();
        assertThat(teams.locked(teamId, List.of(), locked -> true)).isEmpty();
        assertThat(teams.hiddenTeamsOwnedBy(owner))
                .as("탈퇴를 막을지 볼 때만 숨긴 모임을 읽는다")
                .extracting(state -> state.team().id())
                .containsExactly(teamId);

        jdbc.update("UPDATE teams SET moderated_hidden_at = NULL WHERE id = ?", teamId);

        assertThat(teams.read(teamId)).isPresent();
        assertThat(teams.hiddenTeamsOwnedBy(owner)).isEmpty();
        assertThat(teams.teamCountOf(owner)).isEqualTo(1);
        assertThat(teams.endDue(NOW.plusSeconds(60), 10)).containsExactly(teamId);
    }
}
