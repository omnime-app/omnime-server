package com.jaeychoi.omnime.domain.user.account;

/**
 * 랜덤 닉네임 생성 포트.
 *
 * <p>회원가입 시 서버가 닉네임을 자동으로 만든다. 클라이언트가 보낸 값을 신뢰하지 않는다. 난수 생성은
 * 인프라가 맡는다.
 */
public interface NicknameGenerator {

    String generate();
}
