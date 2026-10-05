package com.jaeychoi.omnime.app.api.worker;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.integration.message.AcceptedDelivery;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;

import lombok.RequiredArgsConstructor;

/**
 * 받는 사람 몫으로 저장한 방 글을 해석 요청 하나로 넘긴다. {@code domain:integration}과 {@code domain:interpretation}을 엮는
 * 자리라 워커 쪽에 있다 — 방 묶음을 나눠 줄 때({@link RoomBundleWorker})와 밴드 글 하나를 넘길 때({@link MessageScreeningWorker})가
 * 같은 모양으로 넘긴다.
 *
 * <p>말마다 방에 올라온 시각이 보낸 때가 되고, 받아 둔 메시지와 가명이 표식으로 붙는다. 연동·방·묶음은 요청이 든다.
 */
@Component
@RequiredArgsConstructor
class RoomPostHandOff {

    private final EnqueueInterpretation enqueueInterpretation;

    void handOff(AcceptedDelivery delivery) {
        enqueueInterpretation.enqueueRoomPosts(
                delivery.userId(),
                delivery.providerKey(),
                new RoomOrigin(
                        delivery.connectionId(), delivery.externalRoomId(), delivery.bundleId(), delivery.teamId()),
                delivery.messages().stream()
                        .map(message -> InterpretationMessage.posted(
                                message.text(),
                                message.occurredAt(),
                                new RoomPost(message.messageId(), message.speaker())))
                        .toList());
    }
}
