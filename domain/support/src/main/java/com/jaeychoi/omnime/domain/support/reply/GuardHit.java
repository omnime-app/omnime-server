package com.jaeychoi.omnime.domain.support.reply;

/** 나가는 문 검사에 걸린 종류. 운영 채널에는 종류와 수만 보인다 — 걸린 글 자체를 다시 옮기지 않는다. */
public enum GuardHit {
    EMAIL,
    PHONE,
    CARD_NUMBER,
    /** UUID·요청 id 같은 식별자. */
    IDENTIFIER,
    /** 토큰처럼 생긴 긴 덩어리. */
    SECRET_LIKE,
    /** IP·내부 호스트·허락 밖 주소. */
    NETWORK,
    /** 예외·스택·소스 파일·패키지·표 이름 모양. */
    CODE,
    SQL,
    ENV_NAME,
    /** 모델·업체 이름. */
    VENDOR,
    /** 지시문·프롬프트처럼 서버 안쪽을 가리키는 낱말. */
    INTERNAL_TERM,
    CANARY,
    /** 이 사용자가 아닌 회원의 닉네임. */
    FOREIGN_NAME
}
