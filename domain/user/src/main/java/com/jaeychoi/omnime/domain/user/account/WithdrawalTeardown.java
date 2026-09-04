package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

/**
 * 탈퇴한 계정이 아직 쥐고 있는 <b>살아 있는 장치</b>를 놓는다.
 *
 * <p>탈퇴는 기록을 지우지 않는다({@link WithdrawUser} 참고). 하지만 사용자에게 딸린 행이 전부 기록인
 * 것은 아니다 — 기기 토큰, 연동 자격증명, 웹훅 비밀값, 서명 키는 <b>지금도 무언가를 일으킬 수 있는
 * 장치</b>이고, 기록을 남기기로 한 결정이 그것까지 남기기로 한 결정은 아니다. 그 둘을 가르는 자리가
 * 이 포트다.
 *
 * <p>구현은 관심사마다 하나씩이고 {@code domain:user}는 그중 자기 것만 안다. 기기 토큰과 연동은 다른
 * 도메인 모듈의 것이라 여기서 부를 수 없고, 엮는 일은 {@code app:api}가 한다 — 도메인 모듈끼리
 * 의존하지 않는다는 규칙을 지키면서 탈퇴 한 번이 모든 관심사를 훑게 만드는 유일한 방법이다.
 *
 * <p><b>여러 번 불려도 같은 결과여야 한다.</b> 이미 없는 것을 놓는 것은 실패가 아니다.
 */
public interface WithdrawalTeardown {

    /** 이 관심사가 그 사용자 앞으로 들고 있는 살아 있는 장치를 놓는다. */
    void tearDown(UUID userId);
}
