package com.jaeychoi.omnime.domain.asset;

import java.util.Set;

import lombok.RequiredArgsConstructor;

/**
 * 업로드 가능한 MIME 타입과 최대 파일 크기는 타입별로 정해져 있다. 클라이언트 검증에 기대지 않고
 * 서버가 여기서 강제한다. 어느 버킷에 놓일지({@link AssetVisibility})도 여기서 정한다.
 */
@RequiredArgsConstructor
public enum AssetType {
    IMAGE(Set.of("image/jpeg", "image/png", "image/heic"), 10L * 1024 * 1024, AssetVisibility.PRIVATE),
    DOCUMENT(Set.of(), 0L, AssetVisibility.PRIVATE);

    private final Set<String> allowedMimeTypes;
    private final long maxSizeBytes;
    private final AssetVisibility visibility;

    public boolean supportsMimeType(String mimeType) {
        return allowedMimeTypes.contains(mimeType);
    }

    public long maxSizeBytes() {
        return maxSizeBytes;
    }

    /**
     * 어느 버킷에 놓일지. 클라이언트가 아니라 타입이 정한다.
     *
     * <p>지금은 전부 {@code PRIVATE}이다 — 올라오는 것이 대화 스크린샷뿐이다. 아이콘처럼 원래
     * 공개인 자산을 앱에서 올릴 일이 생기면 그 타입만 {@code PUBLIC}으로 둔다.
     */
    public AssetVisibility visibility() {
        return visibility;
    }
}
