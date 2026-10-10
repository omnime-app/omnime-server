package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 차단 표 — 한 방향 한 줄, 다시 넣어도 처음 시각이 남고, 판정은 방향을 보는 것(초대)과 보지 않는 것(일정·푸시)이 갈린다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcUserBlocksTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcUserBlocks blocks;
    private UUID me;
    private UUID them;

    @BeforeEach
    void setUp() {
        blocks = new JdbcUserBlocks(new NamedParameterJdbcTemplate(jdbc));
        me = user();
        them = user();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", me, them);
    }

    @Test
    void keepsTheFirstBlockAndJudgesBothDirections() {
        blocks.add(new UserBlock(me, them, NOW));
        UserBlock again = blocks.add(new UserBlock(me, them, NOW.plusSeconds(60)));

        assertThat(again.blockedAt()).isEqualTo(NOW);
        assertThat(blocks.blockedBy(me)).containsExactly(new UserBlock(me, them, NOW));
        assertThat(blocks.blockedBy(them)).isEmpty();
        assertThat(blocks.relatedTo(me)).containsExactly(them);
        assertThat(blocks.relatedTo(them)).containsExactly(me);
        assertThat(blocks.eitherWay(them, me)).isTrue();
        assertThat(blocks.blocked(me, them)).isTrue();
        assertThat(blocks.blocked(them, me)).isFalse();
    }

    @Test
    void unblockingRemovesTheRowOnce() {
        blocks.add(new UserBlock(me, them, NOW));

        assertThat(blocks.remove(me, them)).isTrue();
        assertThat(blocks.remove(me, them)).isFalse();
        assertThat(blocks.eitherWay(me, them)).isFalse();
    }

    @Test
    void cannotBlockYourself() {
        assertThatThrownBy(() -> blocks.add(new UserBlock(me, me, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "차단-" + id);
        return id;
    }
}
