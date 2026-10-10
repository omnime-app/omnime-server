package com.jaeychoi.omnime.domain.user.account;

import java.time.Instant;
import java.util.UUID;

/**
 * 탈퇴 유예가 끝난 계정에서 계정 정보를 지운다.
 *
 * <p><b>지우는 것</b> — 소셜 신원(식별자·이메일), 닉네임, 프로필 사진을 가리키는 칸(파일은
 * {@link AnonymizeWithdrawnUsers}가 지운다), 연동 자격증명과 연동 계정 정보, 알림·자동화 설정. <b>남기는 것</b> — 일정·메시지·해석 기록·분석 이벤트·동의 이력, 탈퇴 사유(사람을 가리키는 칸만 비운다). 서비스 추이 분석에 쓰기로 했다
 * (2026-09-12 결정). 보관 사실은 개인정보처리방침과 탈퇴 안내에 적는다.
 *
 * <p>여러 표를 한 트랜잭션에서 고친다. 계정 하나가 반쯤 지워진 채로 남지 않게 한다.
 *
 * <p>이미 지웠거나 그사이 복구된 계정이면 아무것도 하지 않고 {@code false}다. 여러 인스턴스가 같은
 * 계정을 동시에 집어도 한 번만 지워진다.
 */
public interface WithdrawnUserAnonymizer {

    boolean anonymize(UUID userId, Instant anonymizedAt);
}
