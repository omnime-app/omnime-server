package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.bundle.BundledMessage;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 연동한 대화방에서 받아 둔 메시지 하나.
 *
 * <p><b>여기 있는 것은 전부 관문을 통과한 것이다.</b> 저장은 판정 뒤에 일어나고, 걸린 메시지는 DB에
 * 한 번도 닿지 않는다 — 남의 대화를 걸러 낼 것까지 저장했다 지우는 것보다 애초에 쓰지 않는 편이 낫다.
 *
 * <p>{@code occurredAt}은 제공자가 말하는 발생 시각이고 {@code receivedAt}은 웹훅이 우리에게 닿은
 * 시각이다. 둘 다 {@link ScreeningCandidate}가 실어 온 값이므로 저장이 늦어져도 흔들리지 않는다.
 *
 * <p><b>사람마다 한 줄이다.</b> 같은 방을 여러 사람이 골랐으면 본문도 판정도 한 번이지만 저장은 받는 사람
 * 수만큼이다 — 확정된 일정이 어느 대화에서 왔는지 되짚는 것도, 연동을 끊을 때 함께 지우는 것도 사람
 * 단위라서다. 방 묶음도 마찬가지로 나눠 줄 때 받는 사람마다 한 줄씩 쓴다. 방 하나를 여러 사람이 나눠 드는 표는 다음
 * 단계(방 공용 해석)의 일이다.
 *
 * <p>{@code relevanceScore}는 통과시킨 판정의 점수다. 걸린 것의 점수는 남지 않으므로 이 값만으로는
 * 분포의 절반밖에 보이지 않지만, 앵커를 고칠 때 통과선 근처가 어디였는지는 여기서 읽을 수 있다.
 */
public record ReceivedMessage(
        UUID id,
        UUID connectionId,
        String externalRoomId,
        String externalMessageId,
        String body,
        Float relevanceScore,
        Instant occurredAt,
        Instant receivedAt) {

    /** 관문을 통과한 방 메시지를 받는 사람({@code connectionId}) 몫으로 한 줄 만든다. */
    public static ReceivedMessage accepted(ScreeningCandidate candidate, UUID connectionId, Float relevanceScore) {
        return new ReceivedMessage(
                UuidV7.generate(),
                connectionId,
                candidate.externalRoomId(),
                candidate.externalMessageId(),
                candidate.text(),
                relevanceScore,
                candidate.occurredAt(),
                candidate.receivedAt());
    }

    /** 방 묶음의 말 하나를 받는 사람({@code connectionId}) 몫으로 한 줄 만든다. 묶음을 나눠 줄 때 쓴다. */
    public static ReceivedMessage bundled(String externalRoomId, BundledMessage message, UUID connectionId) {
        return new ReceivedMessage(
                UuidV7.generate(),
                connectionId,
                externalRoomId,
                message.externalMessageId(),
                message.text(),
                message.relevanceScore(),
                message.occurredAt(),
                message.receivedAt());
    }
}
