package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.PromptActivation;

/**
 * 켜진 지시문 판(2026-10-16 결정) — 새 판은 후보이고, 서버가 스스로 켜는 것은 켜진 판이 없거나 읽지 못할 때뿐이다. 판 이름이 같은데 글이 다르면
 * 새 글로 덮는다. 켜면 그 서버는 곧바로, 다른 서버는 다시 읽는 간격 안에 따라온다.
 */
class PromptRegistryTest {

    private static final Instant START = Instant.parse("2026-10-16T00:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();

    private final InMemoryPromptVersions versions = new InMemoryPromptVersions();
    private final MutableClock clock = new MutableClock(START);

    private static PromptTemplate router(String version, String text) {
        return new PromptTemplate("router", version, 1, text);
    }

    private static PromptCatalog bundled(PromptTemplate... versioned) {
        List<PromptTemplate> templates = new ArrayList<>(List.of(versioned));
        templates.add(new PromptTemplate("hint", null, 0, "HINT \"{hint}\"\n"));
        return PromptCatalog.of(templates);
    }

    private PromptRegistry registry(PromptCatalog bundled) {
        return new PromptRegistry(versions, bundled, Duration.ofMinutes(1), clock);
    }

    @Test
    void theFirstDeployActivatesWhatItCarries() {
        PromptCatalog current =
                registry(bundled(router("router-1", "ROUTE v1\n"))).current();

        assertThat(current.version("router")).isEqualTo("router-1");
        assertThat(current.text("router")).isEqualTo("ROUTE v1\n");
        assertThat(versions.activations("router"))
                .singleElement()
                .extracting(PromptActivation::activatedBy)
                .isNull();
    }

    /** Q1 — 배포로 들어온 새 판은 후보다. 운영 콘솔에서 켜기 전까지 켜진 판을 쓴다. */
    @Test
    void aNewVersionFromADeployIsOnlyACandidate() {
        registry(bundled(router("router-1", "ROUTE v1\n"))).current();

        PromptRegistry next = registry(bundled(router("router-2", "ROUTE v2\n")));

        assertThat(next.current().version("router")).isEqualTo("router-1");
        assertThat(next.current().text("router")).isEqualTo("ROUTE v1\n");
        assertThat(versions.find("router", "router-2")).isPresent();
        assertThat(versions.activations("router")).hasSize(1);
    }

    /** 다시 배포해도 되돌린 판이 덮이지 않는다 — 이미 본 판은 다시 켜지 않는다. */
    @Test
    void aRedeployKeepsWhatAnOperatorChose() {
        registry(bundled(router("router-1", "ROUTE v1\n"))).current();
        registry(bundled(router("router-2", "ROUTE v2\n"))).current();
        versions.activate("router", "router-2", OWNER, clock.instant());
        versions.activate("router", "router-1", OWNER, clock.instant());

        assertThat(registry(bundled(router("router-2", "ROUTE v2\n"))).current().version("router"))
                .isEqualTo("router-1");
    }

    /** 켜진 판의 답 모양을 새 서버가 읽지 못하면 새 판을 켠다 — 그대로 두면 답을 못 읽어 해석이 모두 실패한다. */
    @Test
    void aNewAnswerSchemaIsActivatedAtOnce() {
        registry(bundled(router("router-1", "ROUTE v1\n"))).current();

        PromptRegistry next = registry(bundled(new PromptTemplate("router", "router-2", 2, "ROUTE v2\n")));

        assertThat(next.current().version("router")).isEqualTo("router-2");
        assertThat(versions.activations("router").getFirst().activatedBy()).isNull();
    }

    /** Q2 — 판 이름을 올리지 않고 글을 고쳤으면 새 글로 덮는다. 그 판이 켜져 있으면 새 글이 쓰인다. */
    @Test
    void anEditedTextUnderTheSameVersionReplacesTheStoredOne() {
        registry(bundled(router("router-1", "ROUTE v1\n"))).current();

        PromptRegistry next = registry(bundled(router("router-1", "ROUTE v1, edited\n")));

        assertThat(next.current().text("router")).isEqualTo("ROUTE v1, edited\n");
        assertThat(versions.activations("router")).hasSize(1);
    }

    /** 다른 서버가 켠 판은 다시 읽는 간격 안에 따라온다. 켠 서버는 곧바로 버린다. */
    @Test
    void followsAnActivationWithinTheRefresh() {
        PromptRegistry registry = registry(bundled(router("router-1", "ROUTE v1\n")));
        registry.current();
        versions.put(router("router-2", "ROUTE v2\n"), clock.instant());
        versions.activate("router", "router-2", OWNER, clock.instant());

        clock.advance(Duration.ofSeconds(59));
        assertThat(registry.current().version("router")).isEqualTo("router-1");
        clock.advance(Duration.ofSeconds(1));
        assertThat(registry.current().version("router")).isEqualTo("router-2");

        versions.activate("router", "router-1", OWNER, clock.instant());
        registry.invalidate();
        assertThat(registry.current().version("router")).isEqualTo("router-1");
    }

    /** 판이 없는 조각(HINT)은 언제나 실린 것이다. */
    @Test
    void partsWithoutAVersionComeFromTheServer() {
        PromptCatalog current =
                registry(bundled(router("router-1", "ROUTE v1\n"))).current();

        assertThat(current.text("hint", Map.of("hint", "모레"))).isEqualTo("HINT \"모레\"\n");
        assertThat(versions.versions())
                .extracting(PromptVersions.StoredPromptVersion::key)
                .containsOnly("router");
    }

    @Test
    void readsOnlyTheAnswerSchemaItCarries() {
        PromptRegistry registry = registry(bundled(router("router-1", "ROUTE v1\n")));

        assertThat(registry.reads("router", 1)).isTrue();
        assertThat(registry.reads("router", 2)).isFalse();
        assertThat(registry.reads("retired", 1)).isFalse();
        assertThat(registry.reads("hint", 0)).isFalse();
    }

    /** 켤 수 있는 판만 켜고, 되돌리기는 바로 앞에 켜져 있던 다른 판이다. */
    @Test
    void activatesAndRollsBack() {
        PromptRegistry registry = registry(bundled(router("router-1", "ROUTE v1\n")));
        registry.current();
        versions.put(router("router-2", "ROUTE v2\n"), clock.instant());
        versions.put(new PromptTemplate("router", "router-3", 2, "ROUTE v3\n"), clock.instant());
        ActivatePromptVersion activate = new ActivatePromptVersion(versions, registry, clock);

        ActivatePromptVersion.Activated on = activate.activate("router", "router-2", OWNER);
        assertThat(on.changed()).isTrue();
        assertThat(on.activation().activatedBy()).isEqualTo(OWNER);
        assertThat(registry.current().text("router")).isEqualTo("ROUTE v2\n");

        assertThat(activate.activate("router", "router-2", OWNER).changed()).isFalse();
        assertThat(versions.activations("router")).hasSize(2);

        assertThatThrownBy(() -> activate.activate("router", "router-9", OWNER))
                .isInstanceOf(PromptVersionNotFoundException.class);
        assertThatThrownBy(() -> activate.activate("router", "router-3", OWNER))
                .isInstanceOf(PromptVersionNotReadableException.class);

        assertThat(activate.rollBack("router", OWNER).activation().version()).isEqualTo("router-1");
        assertThat(registry.current().version("router")).isEqualTo("router-1");
        assertThat(activate.rollBack("router", OWNER).activation().version()).isEqualTo("router-2");
    }

    /** 이 서버가 채우지 않는 값을 바라는 판은 켤 수 없다 — 켜면 지시문을 만들지 못한다. */
    @Test
    void refusesAVersionAskingForAValueTheServerDoesNotFill() {
        PromptRegistry registry = registry(bundled(router("router-1", "ROUTE {max}\n")));
        registry.current();
        versions.put(router("router-2", "ROUTE {max} {newValue}\n"), clock.instant());
        versions.put(router("router-3", "ROUTE\n"), clock.instant());
        ActivatePromptVersion activate = new ActivatePromptVersion(versions, registry, clock);

        assertThatThrownBy(() -> activate.activate("router", "router-2", OWNER))
                .isInstanceOf(PromptVersionNotReadableException.class);
        assertThat(activate.activate("router", "router-3", OWNER).changed()).isTrue();
    }

    @Test
    void cannotRollBackWithoutAnEarlierVersion() {
        PromptRegistry registry = registry(bundled(router("router-1", "ROUTE v1\n")));
        ActivatePromptVersion activate = new ActivatePromptVersion(versions, registry, clock);

        assertThatThrownBy(() -> activate.rollBack("router", OWNER))
                .isInstanceOf(NoEarlierPromptVersionException.class);
        assertThatThrownBy(() -> activate.rollBack("unknown", OWNER))
                .isInstanceOf(PromptVersionNotFoundException.class);
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
