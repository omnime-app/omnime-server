package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;

import lombok.RequiredArgsConstructor;

/**
 * 관문을 통과한 방 메시지를 받는 사람마다 저장한다. 저장이 판정 <b>뒤</b>에 있으므로 이 자리에 닿는
 * 것은 전부 남길 값어치가 있다고 판정된 것뿐이다.
 *
 * <p>판정 자체는 여기 없다. 이 모듈은 무엇이 일정 얘기인지 모르고 알 필요도 없다 — 통과했다는 말과
 * 그 점수를 받아 적는다.
 *
 * <p><b>여기가 사람마다 갈라지는 첫 자리다.</b> 본문 조회와 판정은 방의 메시지 하나에 한 번이고, 저장과
 * 해석 잡은 지금처럼 받는 사람마다 하나씩이다.
 *
 * <p><b>저장하기 전에 받는 사람이 지금도 그 방에 있는지 확인한다</b>({@link VerifyRoomMembership}). 받는
 * 사람은 방을 고른 기록으로 정했는데, 그 기록은 방을 나간 뒤에도 남는다. 본문을 읽어 온 연동만은 확인하지
 * 않는다 — 읽었다는 것이 곧 볼 수 있다는 증명이다. 관문 뒤에서 확인하는 이유는 비용이다. 관문이 걸러 내는
 * 잡담마다 제공자에게 사람 수만큼 묻지 않는다. 확인하지 못한 사람 몫은 한 줄도 쓰지 않는다.
 */
@RequiredArgsConstructor
public class StoreScreenedMessage {

    private final ReceivedMessageRepository messages;
    private final IntegrationConnectionRepository connections;
    private final VerifyRoomMembership membership;

    /**
     * 받는 사람마다 저장하고 해석으로 넘길 것을 돌려준다. 어떤 사람 몫이 빠지는 경우는 둘이다 — 웹훅과
     * 판정 사이에 그 연동이 지워졌거나, 같은 외부 메시지가 그 연동에 이미 저장돼 있다.
     *
     * <p>연동을 먼저 확인하는 이유는 외래 키 때문이다. 없는 연동으로 넣으면 제약 위반이 나고,
     * {@link ReceivedMessageRepository#saveIfAbsent}는 제약 위반을 "이미 있다"로 읽으므로 사라진
     * 연동이 중복으로 둔갑한다.
     */
    public List<AcceptedMessage> store(ScreeningCandidate candidate, Float relevanceScore) {
        return candidate.recipientConnectionIds().stream()
                .flatMap(connectionId -> storeFor(candidate, connectionId, relevanceScore).stream())
                .toList();
    }

    private Optional<AcceptedMessage> storeFor(ScreeningCandidate candidate, UUID connectionId, Float relevanceScore) {
        return connections
                .findById(connectionId)
                .filter(connection -> isStillInTheRoom(candidate, connection))
                .flatMap(connection -> messages.saveIfAbsent(
                                ReceivedMessage.accepted(candidate, connectionId, relevanceScore))
                        .map(stored -> toAccepted(stored, connection)));
    }

    private boolean isStillInTheRoom(ScreeningCandidate candidate, IntegrationConnection connection) {
        if (connection.id().equals(candidate.fetchedByConnectionId())) {
            membership.rememberVerified(connection, candidate.externalRoomId());
            return true;
        }
        return membership.isMember(connection, candidate.externalRoomId());
    }

    private static AcceptedMessage toAccepted(ReceivedMessage stored, IntegrationConnection connection) {
        return new AcceptedMessage(stored.id(), connection.userId(), connection.providerKey(), stored.body());
    }
}
