package com.jaeychoi.omnime.domain.integration.authorization;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 연동 상한의 가장자리. <b>해석 한도와 다른 종류의 상한이다</b> — 저쪽은 한 달 동안 몇 번 썼는지를
 * 세고 달이 바뀌면 스스로 풀리지만, 이쪽은 <b>지금 이 순간 몇 개가 붙어 있는지</b>다. 기다린다고
 * 풀리지 않으므로 초기화도, 시계도 없다.
 */
class IntegrationQuotaBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();

    /** 마지막 한 자리는 열려 있어야 한다. 여기서 막히면 광고한 개수보다 하나 적게 붙는다. */
    @Test
    void allowsTheConnectionThatTakesTheLastSlot() {
        connect("webex-user-1");
        IntegrationQuota quota = new IntegrationQuota(connections, 2);

        assertThat(quota.used(USER_ID)).isEqualTo(1);
        assertThatCode(() -> quota.requireRoomForAnother(USER_ID)).doesNotThrowAnyException();
    }

    /** 딱 채운 다음 한 개가 갈리는 자리다. 안내할 상한이 함께 실려야 화면이 할 일을 말할 수 있다. */
    @Test
    void refusesOneMoreOnceEverySlotIsTaken() {
        connect("webex-user-1");
        connect("webex-user-2");
        IntegrationQuota quota = new IntegrationQuota(connections, 2);

        assertThat(quota.used(USER_ID)).isEqualTo(quota.limit(USER_ID));
        assertThatThrownBy(() -> quota.requireRoomForAnother(USER_ID))
                .isInstanceOf(PlanLimitExceededException.class)
                .extracting(failure -> ((PlanLimitExceededException) failure).limit())
                .as("변환 한도가 아니라 연동 한도로 갈린다 — 사용자가 할 일이 다르다")
                .isEqualTo(PlanLimit.INTEGRATION_LIMIT);
    }

    /**
     * 상한보다 이미 많이 붙어 있는 상태에서도 막아야 한다. 요금제가 내려가면 실제로 그렇게 되고,
     * {@code used == limit}만 보고 있으면 그때 열린다.
     */
    @Test
    void keepsRefusingWhenThereAreAlreadyMoreConnectionsThanTheLimit() {
        connect("webex-user-1");
        connect("webex-user-2");
        connect("webex-user-3");

        assertThatThrownBy(() -> new IntegrationQuota(connections, 2).requireRoomForAnother(USER_ID))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    /** 상한이 0인 요금제에서는 첫 연동부터 막힌다. */
    @Test
    void refusesTheVeryFirstConnectionWhenNoneAreAllowed() {
        IntegrationQuota quota = new IntegrationQuota(connections, 0);

        assertThat(quota.used(USER_ID)).isZero();
        assertThatThrownBy(() -> quota.requireRoomForAnother(USER_ID)).isInstanceOf(PlanLimitExceededException.class);
    }

    /** 상한은 사람마다 따로다. 남이 다 붙였다고 내 첫 연동이 막히면 안 된다. */
    @Test
    void countsOnlyMyOwnConnections() {
        UUID otherUserId = UUID.randomUUID();
        connect(otherUserId, "webex-other-1");
        connect(otherUserId, "webex-other-2");
        IntegrationQuota quota = new IntegrationQuota(connections, 2);

        assertThat(quota.used(USER_ID)).isZero();
        assertThatCode(() -> quota.requireRoomForAnother(USER_ID)).doesNotThrowAnyException();
    }

    /**
     * <b>초기화가 아니라 자리 비우기로 풀린다.</b> 사용자가 할 일이 "기다린다"가 아니라 "하나를
     * 뺀다"인 이유가 이것이다 — 뺀 즉시 다시 붙일 수 있어야 그 안내가 참이 된다.
     */
    @Test
    void opensTheSlotAgainAsSoonAsAConnectionIsRemoved() {
        IntegrationConnection first = connect("webex-user-1");
        connect("webex-user-2");
        IntegrationQuota quota = new IntegrationQuota(connections, 2);
        assertThatThrownBy(() -> quota.requireRoomForAnother(USER_ID)).isInstanceOf(PlanLimitExceededException.class);

        connections.deleteById(first.id());

        assertThat(quota.used(USER_ID)).isEqualTo(1);
        assertThatCode(() -> quota.requireRoomForAnother(USER_ID))
                .as("자리를 비운 그 순간부터 다시 붙일 수 있다")
                .doesNotThrowAnyException();
    }

    /**
     * <b>같은 계정을 다시 붙이는 것은 개수를 늘리지 않는다.</b> 이미 있던 행을 갈아 끼우는 것이라
     * 자리가 늘지 않는다 — 여기가 세어지면 토큰이 죽은 연동에서 빠져나올 길이 없어진다.
     */
    @Test
    void doesNotGrowWhenTheSameAccountIsConnectedAgain() {
        IntegrationConnection first = connect("webex-user-1");
        IntegrationQuota quota = new IntegrationQuota(connections, 1);

        connections.save(first.reconnectedWith(
                new IntegrationIdentity("webex-user-1", "a@example.com", null), tokens("access-9", "refresh-9"), NOW));

        assertThat(quota.used(USER_ID)).as("행을 갈아 끼운 것이지 하나가 는 것이 아니다").isEqualTo(1);
        assertThat(connections.findAllByUserId(USER_ID)).hasSize(1);
    }

    private IntegrationConnection connect(String externalAccountId) {
        return connect(USER_ID, externalAccountId);
    }

    private IntegrationConnection connect(UUID userId, String externalAccountId) {
        return connections.save(IntegrationConnection.connect(
                userId,
                IntegrationFixture.TEAM_ID,
                WEBEX,
                new IntegrationIdentity(externalAccountId, "a@example.com", null),
                tokens("access-1", "refresh-1"),
                NOW));
    }

    /** 모임 수명으로 해제를 기다리는 연동은 세지 않는다 — 넘기거나 끝난 그 순간 자리가 빈다. */
    @Test
    void doesNotCountConnectionsAwaitingDisconnect() {
        connect("webex-user-1");
        connect("webex-user-2");
        IntegrationQuota quota = new IntegrationQuota(connections, 2);

        connections.requestDisconnectByTeamId(
                IntegrationFixture.TEAM_ID, IntegrationDisconnectReason.OWNER_CHANGED, Instant.now());

        assertThat(quota.used(USER_ID)).isZero();
    }

    /** 무료 2개는 모든 모임을 합친 수다. 문구도 그렇게 말한다. */
    @Test
    void countsAcrossAllTeamsIOwn() {
        connect("webex-user-1");
        connections.save(IntegrationConnection.connect(
                USER_ID,
                UUID.randomUUID(),
                IntegrationFixture.WEBEX,
                new IntegrationIdentity("webex-user-9", null, null),
                IntegrationFixture.tokens("a", "r"),
                Instant.now()));
        IntegrationQuota quota = new IntegrationQuota(connections, 2);

        assertThatThrownBy(() -> quota.requireRoomForAnother(USER_ID))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessage("연동은 모든 모임을 합쳐 2개까지 할 수 있어요");
    }
}
