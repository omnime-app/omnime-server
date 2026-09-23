package com.jaeychoi.omnime.domain.appversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 이 값이 틀리면 모든 앱이 막히거나 아무도 막히지 않는다. 콘솔에서 저장할 때 걸러야 한다. */
class ManageAppVersionPoliciesTest {

    private static final UUID ADMIN = UUID.randomUUID();

    private final Map<String, AppVersionPolicy> rows =
            new HashMap<>(Map.of("ios", new AppVersionPolicy("ios", "0.0.0", "0.0.0", Instant.EPOCH)));
    private final List<String> edited = new ArrayList<>();

    private final AppVersionPolicyRepository repository = new AppVersionPolicyRepository() {
        @Override
        public Optional<AppVersionPolicy> find(String platform) {
            return Optional.ofNullable(rows.get(platform));
        }

        @Override
        public List<AppVersionPolicy> findAll() {
            return List.copyOf(rows.values());
        }

        @Override
        public boolean update(String platform, String minimumVersion, String latestVersion) {
            if (!rows.containsKey(platform)) {
                return false;
            }
            rows.put(platform, new AppVersionPolicy(platform, minimumVersion, latestVersion, Instant.now()));
            return true;
        }
    };

    private final ManageAppVersionPolicies manage =
            new ManageAppVersionPolicies(repository, (admin, platform, ip) -> edited.add(platform));

    @Test
    void savesTheNewPolicyAndRecordsWhoChangedIt() {
        AppVersionPolicy saved = manage.edit(ADMIN, "IOS", "1.6", "1.7.0", "127.0.0.1");

        assertThat(saved.minimumVersion()).isEqualTo("1.6");
        assertThat(saved.latestVersion()).isEqualTo("1.7.0");
        assertThat(edited).containsExactly("ios");
    }

    @Test
    void refusesAVersionThatIsNotNumbers() {
        for (String bad : new String[] {"v1.6", "", "1..2", "1.6.1.2", "1.6-beta"}) {
            assertThatThrownBy(() -> manage.edit(ADMIN, "ios", bad, "9.0", "ip"))
                    .as(bad)
                    .isInstanceOf(InvalidAppVersionPolicyException.class);
        }
        assertThat(edited).isEmpty();
    }

    /** 최소가 최신보다 높으면 모든 앱이 막히는데 안내할 새 버전은 없는 상태가 된다. */
    @Test
    void refusesAMinimumAboveTheLatest() {
        assertThatThrownBy(() -> manage.edit(ADMIN, "ios", "1.10", "1.9", "ip"))
                .isInstanceOf(InvalidAppVersionPolicyException.class);
    }

    @Test
    void comparesNumbersNotText() {
        assertThat(AppVersionPolicy.compare("1.10", "1.9")).isPositive();
        assertThat(AppVersionPolicy.compare("1.6", "1.6.0")).isZero();
        manage.edit(ADMIN, "ios", "1.9", "1.10", "ip");
    }

    /** 행은 마이그레이션이 만든다. 콘솔이 없는 플랫폼을 지어내지 않는다. */
    @Test
    void refusesAPlatformWithoutAPolicy() {
        assertThatThrownBy(() -> manage.edit(ADMIN, "android", "1.0", "1.0", "ip"))
                .isInstanceOf(AppVersionPolicyNotFoundException.class);
        assertThat(edited).isEmpty();
    }
}
