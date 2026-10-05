package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 메신저 방에서 온 요청의 픽스처. 테스트가 신경 쓰지 않는 연동·방·받아 둔 메시지 id는 새로 뽑아 채운다.
 */
public final class RoomJobs {

    private RoomJobs() {}

    /** 어느 연동의 어느 방 묶음. */
    public static RoomOrigin bundleOrigin() {
        return new RoomOrigin(UUID.randomUUID(), "room-1", UUID.randomUUID(), null);
    }

    /** 방에 올라온 글 하나. 말한 사람은 A다. */
    public static InterpretationMessage post(String text, Instant postedAt) {
        return InterpretationMessage.posted(text, postedAt, new RoomPost(UUID.randomUUID(), "A"));
    }

    /** 글 하나로 된 방 묶음의 요청. */
    public static InterpretationJob single(UUID userId, String providerKey, String text, Instant at) {
        return InterpretationJob.fromRoom(userId, providerKey, bundleOrigin(), List.of(post(text, at)), at);
    }
}
