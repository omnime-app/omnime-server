package com.jaeychoi.omnime.domain.integration.calendar;

/**
 * 계정의 캘린더 동기화 비밀값을 만드는 포트.
 *
 * <p>사용자 id나 가입 시각처럼 짐작할 수 있는 것에서 유도하지 않는다. 유도하면 그 재료를 아는 쪽이
 * 남의 미러 표시를 위조할 수 있고, 그 순간 서명은 아무것도 지키지 않는다. 구현은 암호학적 난수여야
 * 하므로 도메인이 직접 만들지 않고 포트로 받는다 — {@code AuthorizationStateGenerator}와 같은 이유다.
 */
public interface CalendarSyncSecretGenerator {

    String generate();
}
