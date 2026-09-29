package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 관문을 통과해 방 묶음 통에 들어간 메시지 하나. <b>아직 누구 몫으로도 저장되지 않았다</b> — 저장은 묶음을 나눠 줄 때 받는 사람마다
 * 한다. 그때 필요한 것(누가 받는지, 누가 본문을 읽어 왔는지, 관문 점수)을 전부 들고 있어야 나눠 주는 쪽이 제공자를 다시 부르지
 * 않는다.
 *
 * <p>{@code speakerKey}는 같은 사람인지만 견줄 수 있는 값이다({@link RecentMessage}와 같다). 묶음을 읽을 때 가명이 된다.
 */
public record BundledMessage(
        String externalMessageId,
        String speakerKey,
        String text,
        Instant occurredAt,
        Instant receivedAt,
        Float relevanceScore,
        UUID fetchedByConnectionId,
        List<UUID> recipientConnectionIds) {

    public BundledMessage {
        recipientConnectionIds = List.copyOf(recipientConnectionIds);
    }

    public static BundledMessage passed(ScreeningCandidate candidate, Float relevanceScore) {
        return new BundledMessage(
                candidate.externalMessageId(),
                candidate.roomSpeaker().externalAuthorId(),
                candidate.text(),
                candidate.occurredAt(),
                candidate.receivedAt(),
                relevanceScore,
                candidate.fetchedByConnectionId(),
                candidate.recipientConnectionIds());
    }

    /** 이 말이 방의 최근 말로 남는 모양. 통과한 말도 다음 묶음의 문맥이 된다. */
    public RecentMessage asRecent() {
        return new RecentMessage(speakerKey, text, occurredAt);
    }
}
