package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.bundle.ClaimRoomBundles;
import com.jaeychoi.omnime.domain.interpretation.ai.SentMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomContextLookup;

import lombok.RequiredArgsConstructor;

/**
 * 해석이 읽는 방 묶음 앞의 말(PREVIOUS). 방 묶음 통이 나눠 줄 때 묶음 id로 남겨 둔 문맥을 해석의 말 모양으로 옮긴다 —
 * {@code domain:interpretation}은 방 묶음 통을 모르므로 둘을 함께 아는 여기서 잇는다.
 */
@RequiredArgsConstructor
public final class RoomBundleContextLookup implements RoomContextLookup {

    private final ClaimRoomBundles bundles;

    @Override
    public List<SentMessage> previousOf(UUID bundleId) {
        return bundles.contextOf(bundleId).stream()
                .map(each -> new SentMessage(each.text(), List.of(), each.occurredAt(), each.speaker()))
                .toList();
    }
}
