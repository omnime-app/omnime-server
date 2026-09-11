package com.jaeychoi.omnime.domain.user.account;

import java.time.Instant;
import java.util.UUID;

/**
 * 보관 기간이 끝난 탈퇴 계정의 기록을 지운다. 일정·해석·연동·받은 메시지까지 계정에 매달린 것은 모두
 * 함께 사라진다. 저장소의 파일은 여기서 지우지 않는다 — {@link WithdrawnUserFiles}가 먼저 지운다.
 */
public interface WithdrawnUserPurger {

    /**
     * {@code withdrawnBefore} 전에 탈퇴한 계정일 때만 지운다. 그사이 복구됐거나 이미 지워졌으면
     * 아무것도 하지 않고 {@code false}다.
     */
    boolean purge(UUID userId, Instant withdrawnBefore);
}
