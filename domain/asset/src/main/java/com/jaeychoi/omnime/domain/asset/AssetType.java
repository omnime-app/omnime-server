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
    /**
     * 프로필 사진. 사용자가 남에게 보이려고 고른 사진이라 공개 버킷에 놓고 만료 없는 주소를 준다(2026-10-05 결정). 대화
     * 스크린샷({@link #IMAGE})과 타입을 나눈 것은 그쪽이 공개 버킷에 섞여 들지 않게 하려는 것이다.
     */
    PROFILE_PHOTO(Set.of("image/jpeg", "image/png", "image/heic"), 10L * 1024 * 1024, AssetVisibility.PUBLIC),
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
     * <p>{@link #PROFILE_PHOTO}만 {@code PUBLIC}이다. 나머지는 대화 스크린샷처럼 남에게 보일 이유가 없는 것이다.
     */
    public AssetVisibility visibility() {
        return visibility;
    }
}
