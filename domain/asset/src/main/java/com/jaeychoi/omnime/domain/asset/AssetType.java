package com.jaeychoi.omnime.domain.asset;

import java.util.Set;

/**
 * 업로드 가능한 MIME 타입과 최대 파일 크기는 타입별로 정해져 있다. 클라이언트 검증에 기대지 않고
 * 서버가 여기서 강제한다.
 */
public enum AssetType {
    IMAGE(Set.of("image/jpeg", "image/png", "image/heic"), 10L * 1024 * 1024),
    AUDIO(Set.of("audio/m4a", "audio/mpeg", "audio/wav"), 50L * 1024 * 1024),
    DOCUMENT(Set.of(), 0L);

    private final Set<String> allowedMimeTypes;
    private final long maxSizeBytes;

    AssetType(Set<String> allowedMimeTypes, long maxSizeBytes) {
        this.allowedMimeTypes = allowedMimeTypes;
        this.maxSizeBytes = maxSizeBytes;
    }

    public boolean supportsMimeType(String mimeType) {
        return allowedMimeTypes.contains(mimeType);
    }

    public long maxSizeBytes() {
        return maxSizeBytes;
    }
}
