package com.jaeychoi.omnime.infrastructure.persistence.interpretation.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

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

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.PromptActivation;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.Registration;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.StoredPromptVersion;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 지시문 판 표 — 올리기가 새 판·같은 판·덮은 판을 가르는지, 열쇠마다 가장 늦게 켠 판이 지금 판인지. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcPromptVersionsTest {

    private static final Instant NOW = Instant.parse("2026-10-16T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcPromptVersions versions;

    @BeforeEach
    void setUp() {
        versions = new JdbcPromptVersions(new NamedParameterJdbcTemplate(jdbc));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM ai_prompt_activations");
        jdbc.update("DELETE FROM ai_prompt_versions");
        jdbc.update("DELETE FROM admins");
    }

    @Test
    void registersNewSameAndReplaced() {
        PromptTemplate first = new PromptTemplate("router", "router-1", 1, "ROUTE {x}\n");

        assertThat(versions.register(first, NOW)).isEqualTo(Registration.NEW);
        assertThat(versions.register(first, NOW.plusSeconds(60))).isEqualTo(Registration.SAME);
        assertThat(versions.register(
                        new PromptTemplate("router", "router-1", 1, "ROUTE {x}, edited\n"), NOW.plusSeconds(120)))
                .isEqualTo(Registration.REPLACED);

        assertThat(versions.find("router", "router-1"))
                .hasValueSatisfying(found -> assertThat(found.text()).isEqualTo("ROUTE {x}, edited\n"));
        assertThat(versions.versions()).singleElement().satisfies(stored -> {
            assertThat(stored.registeredAt()).isEqualTo(NOW);
            assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(120));
            assertThat(stored.length()).isEqualTo("ROUTE {x}, edited\n".length());
            assertThat(stored.sha256()).hasSize(64);
        });
        assertThat(versions.find("router", "router-9")).isEmpty();
    }

    @Test
    void theLatestActivationPerKeyIsActive() {
        versions.register(new PromptTemplate("router", "router-1", 1, "ROUTE v1\n"), NOW);
        versions.register(new PromptTemplate("router", "router-2", 1, "ROUTE v2\n"), NOW);
        versions.register(new PromptTemplate("view", "view-1", 1, "VIEW v1\n"), NOW);
        UUID owner = admin();

        versions.activate("router", "router-1", null, NOW);
        versions.activate("view", "view-1", null, NOW);
        versions.activate("router", "router-2", owner, NOW.plusSeconds(60));
        // 같은 때 두 번 켜면 나중 줄이 늦은 줄이다(id 차례).
        PromptActivation back = versions.activate("router", "router-1", owner, NOW.plusSeconds(60));

        assertThat(versions.active())
                .extracting(PromptTemplate::key, PromptTemplate::version)
                .containsExactlyInAnyOrder(tuple("router", "router-1"), tuple("view", "view-1"));
        assertThat(versions.activations("router"))
                .extracting(PromptActivation::version)
                .containsExactly("router-1", "router-2", "router-1");
        assertThat(versions.activations("router").getFirst()).isEqualTo(back);
        assertThat(versions.activations("view").getFirst().activatedBy()).isNull();
        assertThat(versions.versions())
                .extracting(StoredPromptVersion::key, StoredPromptVersion::version)
                .hasSize(3);
    }

    private UUID admin() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'x', 'OWNER', 'ACTIVE', now(), now())",
                id,
                id + "@example.com");
        return id;
    }
}
