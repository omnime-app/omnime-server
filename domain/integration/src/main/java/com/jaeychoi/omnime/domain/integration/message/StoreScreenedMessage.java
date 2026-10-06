package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundledMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundle;
import com.jaeychoi.omnime.domain.integration.message.bundle.SpeakerPseudonyms;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;

import lombok.RequiredArgsConstructor;

/**
 * 관문을 통과한 방 메시지를 받는 사람마다 저장한다. 저장이 판정 <b>뒤</b>에 있으므로 이 자리에 닿는
 * 것은 전부 남길 값어치가 있다고 판정된 것뿐이다.
 *
 * <p>판정 자체는 여기 없다. 이 모듈은 무엇이 일정 얘기인지 모르고 알 필요도 없다 — 통과했다는 말과
 * 그 점수를 받아 적는다.
 *
 * <p><b>여기가 사람마다 갈라지는 첫 자리다.</b> 본문 조회와 판정은 방의 메시지 하나에 한 번이고, 저장과 해석 잡은 받는 사람마다
 * 하나씩이다. 들어오는 모양은 둘이다.
 *
 * <ul>
 *   <li><b>방 묶음</b>({@link RoomBundle}) — 웹훅으로 받는 제공자. 방이 조용해질 때까지 모은 말을 받는 사람마다 한 번에 저장하고,
 *       그 사람 몫이 해석 요청 하나가 된다. 말한 사람은 묶음의 가명으로 적어 넘긴다
 *   <li><b>글 하나</b>({@link ScreeningCandidate}) — 연동 하나가 읽어 온 글(네이버 밴드). 받는 사람은 읽어 온 연동 하나이고 글
 *       하나가 요청 하나다
 * </ul>
 *
 * <p><b>저장하기 전에 받는 사람이 지금도 그 방에 있는지 확인한다</b>({@link VerifyRoomMembership}). 받는
 * 사람은 방을 고른 기록으로 정했는데, 그 기록은 방을 나간 뒤에도 남는다. 본문을 읽어 온 연동만은 확인하지
 * 않는다 — 읽었다는 것이 곧 볼 수 있다는 증명이다. 관문 뒤에서 확인하는 이유는 비용이다. 관문이 걸러 내는
 * 잡담마다 제공자에게 사람 수만큼 묻지 않는다. 확인하지 못한 사람 몫은 한 줄도 쓰지 않는다.
 *
 * <p>연동을 먼저 확인하는 이유는 외래 키 때문이다. 없는 연동으로 넣으면 제약 위반이 나고,
 * {@link ReceivedMessageRepository#saveIfAbsent}는 제약 위반을 "이미 있다"로 읽으므로 사라진 연동이 중복으로 둔갑한다.
 */
@RequiredArgsConstructor
public class StoreScreenedMessage {

    private final ReceivedMessageRepository messages;
    private final IntegrationConnectionRepository connections;
    private final VerifyRoomMembership membership;

    /**
     * 연동 하나가 읽어 온 글을 받는 사람마다 저장하고 해석으로 넘길 것을 돌려준다. 어떤 사람 몫이 빠지는 경우는 둘이다 — 읽기와
     * 판정 사이에 그 연동이 지워졌거나, 같은 외부 메시지가 그 연동에 이미 저장돼 있다.
     */
    public List<AcceptedDelivery> store(ScreeningCandidate candidate, Float relevanceScore) {
        return candidate.recipientConnectionIds().stream()
                .flatMap(connectionId -> storeFor(candidate, connectionId, relevanceScore).stream())
                .toList();
    }

    private Optional<AcceptedDelivery> storeFor(ScreeningCandidate candidate, UUID connectionId, Float relevanceScore) {
        return connections
                .findById(connectionId)
                .filter(connection -> isStillInTheRoom(
                        connection,
                        candidate.externalRoomId(),
                        connection.id().equals(candidate.fetchedByConnectionId())))
                .flatMap(connection -> messages.saveIfAbsent(
                                ReceivedMessage.accepted(candidate, connectionId, relevanceScore))
                        .map(stored -> new AcceptedDelivery(
                                connection.id(),
                                connection.userId(),
                                connection.teamId(),
                                connection.providerKey(),
                                stored.externalRoomId(),
                                null,
                                List.of(new AcceptedMessage(stored.id(), stored.body(), stored.occurredAt(), null)))));
    }

    /**
     * 묶음을 받을 사람 — 묶음의 말을 하나라도 받을 연동 가운데 아직 있고, 지금도 그 방에 있는 연동. <b>제공자에게 묻는 일은 여기서
     * 끝낸다</b> — 저장({@link #storeBundleFor})은 트랜잭션 안에서 부를 수 있어야 하고, 그 안에서 바깥 호출을 기다리지 않는다.
     */
    public List<IntegrationConnection> bundleRecipients(RoomBundle bundle) {
        return bundle.recipientConnectionIds().stream()
                .flatMap(connectionId -> connections.findById(connectionId).stream())
                .filter(connection ->
                        isStillInTheRoom(connection, bundle.room().externalRoomId(), bundle.readBy(connection.id())))
                .toList();
    }

    /**
     * 묶음에서 이 사람이 받을 말을 이 사람 몫으로 저장하고, 해석 요청 하나로 넘길 것을 돌려준다. 이미 저장돼 있던 말은 빠진다 — 같은
     * 말이 두 번 해석되지 않는다. 남은 것이 없으면 빈 값이다.
     *
     * <p><b>다시 불러도 같다.</b> 나눠 주다 죽은 묶음을 다른 서버가 이어받아 다시 부르면, 이 저장과 해석 잡을 한 트랜잭션에 넣은
     * 사람 몫은 말이 이미 있어 빈 값이 되고, 넣지 못한 사람 몫은 처음처럼 저장된다.
     */
    public Optional<AcceptedDelivery> storeBundleFor(RoomBundle bundle, IntegrationConnection recipient) {
        String room = bundle.room().externalRoomId();
        SpeakerPseudonyms pseudonyms = bundle.pseudonyms();
        List<AcceptedMessage> stored = bundle.messagesFor(recipient.id()).stream()
                .flatMap(message -> messages
                        .saveIfAbsent(ReceivedMessage.bundled(room, message, recipient.id()))
                        .map(saved -> accepted(saved, message, pseudonyms))
                        .stream())
                .toList();
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new AcceptedDelivery(
                recipient.id(),
                recipient.userId(),
                recipient.teamId(),
                recipient.providerKey(),
                room,
                bundle.id(),
                stored));
    }

    private static AcceptedMessage accepted(
            ReceivedMessage saved, BundledMessage message, SpeakerPseudonyms pseudonyms) {
        return new AcceptedMessage(saved.id(), saved.body(), saved.occurredAt(), pseudonyms.of(message.speakerKey()));
    }

    private boolean isStillInTheRoom(IntegrationConnection connection, String externalRoomId, boolean readTheBody) {
        if (readTheBody) {
            membership.rememberVerified(connection, externalRoomId);
            return true;
        }
        return membership.isMember(connection, externalRoomId);
    }
}
