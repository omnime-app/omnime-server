package com.jaeychoi.omnime.domain.user.account;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 사용자마다 올린 사진(객체 키 → 자산 id)과 지운 자산을 들고 있는 대역. 지우기를 실패하게 만들 수도 있다. */
final class FakeProfilePhotoAssets implements ProfilePhotoAssets {

    private final Map<String, UUID> owners = new HashMap<>();
    private final Map<String, UUID> images = new HashMap<>();
    private final List<UUID> deleted = new ArrayList<>();
    private boolean deleteFails;

    /** 이 사용자가 올린 사진 하나. 자산 id를 돌려준다. */
    UUID uploaded(UUID userId, String objectKey) {
        UUID assetId = UUID.randomUUID();
        owners.put(objectKey, userId);
        images.put(objectKey, assetId);
        return assetId;
    }

    void failDeletes() {
        deleteFails = true;
    }

    List<UUID> deleted() {
        return List.copyOf(deleted);
    }

    @Override
    public Optional<UUID> imageOf(UUID userId, String objectKey) {
        return userId.equals(owners.get(objectKey)) ? Optional.of(images.get(objectKey)) : Optional.empty();
    }

    @Override
    public void delete(UUID userId, UUID assetId) {
        if (deleteFails) {
            throw new IllegalStateException("storage is down");
        }
        deleted.add(assetId);
    }
}
