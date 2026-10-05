package com.jaeychoi.omnime.domain.user.account;

import java.util.Optional;
import java.util.UUID;

/**
 * 프로필 사진으로 쓰는 자산. {@code domain:user}는 자산을 모르므로 엮는 일은 {@code app:api}가 한다 — 사진 올리기는
 * {@code POST /v1/assets/upload-url}(type PROFILE_PHOTO)이고, 그 사진은 공개 버킷에 놓여 만료 없는 주소로 보인다.
 */
public interface ProfilePhotoAssets {

    /**
     * 올린 사진의 객체 키를 자산 id로 바꾼다. 키는 요청 본문에 실려 오는 값이라 <b>그 사용자의 프로필 사진(PROFILE_PHOTO)인지</b>를 함께 본다.
     *
     * @return 그 사용자의 사진이 아니거나 없으면 비어 있다
     */
    Optional<UUID> imageOf(UUID userId, String objectKey);

    /**
     * 사진 자산을 저장소의 파일까지 지운다. 이미 없거나, <b>다른 자리가 아직 가리키면</b> 아무 일도 하지 않는다 — 그때는
     * 프로필에서 연결이 끊긴 것일 뿐이다. 그래서 프로필의 연결을 먼저 끊은 뒤에 부른다.
     */
    void delete(UUID userId, UUID assetId);
}
