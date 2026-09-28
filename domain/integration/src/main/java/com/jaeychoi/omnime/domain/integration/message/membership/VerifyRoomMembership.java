package com.jaeychoi.omnime.domain.integration.message.membership;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;

import lombok.extern.slf4j.Slf4j;

/**
 * 받는 사람이 지금도 그 방의 구성원인지 확인한다. 같은 방의 메시지를 한 번 받아 나눠 줄 때, 나눠 주기 직전에
 * 한 사람씩 부른다.
 *
 * <p><b>닫힌 쪽으로 실패한다.</b> 제공자가 답하지 못하면(오류·시간 초과·토큰 거절·재동의 필요·확인할
 * 어댑터가 없음) 그 사람은 이번 메시지를 받지 못한다. 한 건을 놓치는 것보다 나간 방의 대화를 건네는 것이
 * 나쁘다. 그 실패는 기억하지 않는다 — 다음 메시지에서 다시 묻는다.
 *
 * <p>답은 {@link RoomMembershipMemory}에 10분 기억한다. 기억이 흔들리면 기억 없이 제공자에게 묻는다.
 *
 * <p>로그에는 연동 id와 제공자만 남긴다. 본문도 방 id도 남기지 않는다.
 */
@Slf4j
public class VerifyRoomMembership {

    private final Map<String, RoomMembershipGateway> gateways;
    private final RoomMembershipMemory memory;
    private final RefreshIntegrationConnection refresh;

    public VerifyRoomMembership(
            List<RoomMembershipGateway> gateways, RoomMembershipMemory memory, RefreshIntegrationConnection refresh) {
        Map<String, RoomMembershipGateway> byProviderKey = new LinkedHashMap<>();
        gateways.forEach(gateway -> byProviderKey.put(gateway.providerKey(), gateway));
        this.gateways = Map.copyOf(byProviderKey);
        this.memory = memory;
        this.refresh = refresh;
    }

    public boolean isMember(IntegrationConnection connection, String externalRoomId) {
        RoomMemberKey key = new RoomMemberKey(connection.providerKey(), externalRoomId, connection.id());
        Optional<Boolean> remembered = recall(key);
        if (remembered.isPresent()) {
            return remembered.get();
        }

        RoomMembershipGateway gateway = gateways.get(connection.providerKey());
        if (gateway == null) {
            log.warn(
                    "no membership check for {}, leaving connection {} out", connection.providerKey(), connection.id());
            return false;
        }
        boolean member;
        try {
            member = gateway.isMember(refresh.ensureFreshAccessToken(connection), externalRoomId);
        } catch (IntegrationNeedsReconsentException needsReconsent) {
            log.info("membership not checked, connection {} needs reconsent; leaving it out", connection.id());
            return false;
        } catch (RuntimeException unanswered) {
            // 어댑터가 감싸지 못한 실패(설정 누락 등)까지 여기서 닫는다. 어느 쪽이든 결말은 "이번에는 주지 않는다"다.
            log.warn(
                    "{} membership check failed for connection {}, leaving it out: {}",
                    connection.providerKey(),
                    connection.id(),
                    unanswered.toString());
            return false;
        }
        remember(key, member);
        if (!member) {
            log.info(
                    "connection {} is no longer in the room on {}, leaving it out",
                    connection.id(),
                    connection.providerKey());
        }
        return member;
    }

    /** 본문을 읽어 온 연동은 그 자체로 구성원임이 증명됐다. 다음 확인에서 제공자를 부르지 않게 기억해 둔다. */
    public void rememberVerified(IntegrationConnection connection, String externalRoomId) {
        remember(new RoomMemberKey(connection.providerKey(), externalRoomId, connection.id()), true);
    }

    private Optional<Boolean> recall(RoomMemberKey key) {
        try {
            return memory.recall(key);
        } catch (RuntimeException unavailable) {
            log.warn("membership memory did not answer, asking the provider: {}", unavailable.toString());
            return Optional.empty();
        }
    }

    private void remember(RoomMemberKey key, boolean member) {
        try {
            memory.remember(key, member);
        } catch (RuntimeException unavailable) {
            log.warn("membership memory could not remember an answer: {}", unavailable.toString());
        }
    }
}
