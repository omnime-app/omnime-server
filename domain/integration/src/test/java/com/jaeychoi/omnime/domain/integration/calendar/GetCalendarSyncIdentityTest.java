package com.jaeychoi.omnime.domain.integration.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

/**
 * 이 유스케이스가 지키는 것은 하나다 — <b>한 계정의 비밀값은 한 번 정해지면 바뀌지 않는다.</b> 바뀌면
 * 그 계정이 이미 기기 캘린더에 남긴 미러가 전부 남의 것으로 보여 다시 미러링되고, 사용자 캘린더에
 * 일정이 두 벌이 된다.
 */
class GetCalendarSyncIdentityTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryIdentities identities = new InMemoryIdentities();
    private final CountingSecrets secrets = new CountingSecrets();

    private final GetCalendarSyncIdentity getIdentity = new GetCalendarSyncIdentity(identities, secrets);

    /** 발급을 별도 호출로 두면 그것을 놓친 기기가 계속 실패하므로, 없을 때 만든다. */
    @Test
    void makesTheSecretOnTheFirstCallAndAnswersWithTheSameOneAfterwards() {
        String first = getIdentity.get(USER_ID).secret();

        assertThat(getIdentity.get(USER_ID).secret()).isEqualTo(first);
        assertThat(secrets.generated).hasValue(1);
    }

    /**
     * 첫 호출이 겹치는 경우다. 두 호출 모두 읽기에서 "없음"을 보고 각자 만든 값으로 넣으러 가지만,
     * 실제로 저장되는 것은 하나다. 진 쪽이 자기가 만든 값을 그대로 돌려주면 기기가 서버에 없는
     * 비밀값으로 서명하고, 그 미러는 다음 동기화에서 남의 것으로 보인다.
     */
    @Test
    void answersWithTheStoredSecretWhenAnotherWriterWonTheFirstCall() {
        identities.beforeInsert = () -> identities.stored.put(USER_ID, new CalendarSyncIdentity(USER_ID, "winner"));

        assertThat(getIdentity.get(USER_ID).secret()).isEqualTo("winner");
    }

    /** 계정마다 다른 값이어야 한 기기를 거쳐 간 두 계정이 서로의 미러를 가려낼 수 있다. */
    @Test
    void givesADifferentSecretToEachAccount() {
        assertThat(getIdentity.get(USER_ID).secret())
                .isNotEqualTo(getIdentity.get(UUID.randomUUID()).secret());
    }

    /**
     * record의 기본 {@code toString}은 모든 필드를 찍는다. 로그 한 줄에 실리면 그것을 읽은 쪽이 그
     * 계정의 미러 표시를 위조할 수 있으므로 가려져 있어야 한다.
     */
    @Test
    void keepsTheSecretOutOfItsOwnToString() {
        CalendarSyncIdentity identity = getIdentity.get(USER_ID);

        assertThat(identity).hasToString("CalendarSyncIdentity[userId=" + USER_ID + ", secret=***]");
        assertThat(identity.toString()).doesNotContain(identity.secret());
    }

    private static final class CountingSecrets implements CalendarSyncSecretGenerator {

        private final AtomicInteger generated = new AtomicInteger();

        @Override
        public String generate() {
            return "secret-" + generated.incrementAndGet();
        }
    }

    /** 계정당 한 행이라는 제약이 판정한다. 대역도 같은 규칙으로 이미 있는 값을 지키고 돌려준다. */
    private static final class InMemoryIdentities implements CalendarSyncIdentityRepository {

        private final Map<UUID, CalendarSyncIdentity> stored = new LinkedHashMap<>();

        private Runnable beforeInsert = () -> {};

        @Override
        public Optional<CalendarSyncIdentity> findByUserId(UUID userId) {
            return Optional.ofNullable(stored.get(userId));
        }

        @Override
        public void deleteByUserId(UUID userId) {
            stored.remove(userId);
        }

        @Override
        public CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity) {
            beforeInsert.run();
            return stored.putIfAbsent(identity.userId(), identity) == null ? identity : stored.get(identity.userId());
        }
    }
}
