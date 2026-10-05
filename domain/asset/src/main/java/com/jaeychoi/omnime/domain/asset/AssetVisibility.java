package com.jaeychoi.omnime.domain.asset;

/**
 * 이 자산이 어느 저장소에 놓이는지.
 *
 * <p>버킷이 둘인 이유는 R2가 <b>객체 단위 ACL이 없고 공개 여부가 버킷 단위 설정</b>이기 때문이다.
 * 한 버킷에 섞어 두면 공개로 바꾸는 순간 그 안의 전부가 함께 공개된다.
 *
 * <p><b>클라이언트가 고르지 않는다.</b> {@link AssetType}이 정한다 — 고르게 두면 사용자가 자기
 * 대화 스크린샷을 공개 버킷에 올릴 수 있다.
 */
public enum AssetVisibility {
    /** 사용자가 올린 것. 읽기는 만료되는 서명 주소로만 내준다. */
    PRIVATE,
    /** 프로필 사진처럼 보이려고 올린 것. 영구 주소를 준다. 객체 키는 {@code public/}으로 시작한다. */
    PUBLIC
}
