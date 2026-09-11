package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

/**
 * 탈퇴한 계정이 저장소에 올린 파일을 지운다. {@code domain:user}는 자산을 알지 못하므로 엮는 일은
 * {@code app:api}가 한다.
 *
 * <p>파일을 가리키는 행은 남긴다 — 행은 계정과 함께 지워진다. 이미 없는 파일은 오류가 아니다. 하나라도
 * 못 지우면 던져서, 부르는 쪽이 계정 행을 지우지 않고 다음 회차에 다시 시도하게 한다.
 */
@FunctionalInterface
public interface WithdrawnUserFiles {

    void deleteAll(UUID userId);
}
