package com.jaeychoi.omnime.domain.user.consent;

import java.util.List;
import java.util.UUID;

public interface UserConsentRepository {

    /** 동의 이력을 append로 저장한다. 기존 행을 덮어쓰지 않는다. */
    List<UserConsent> saveAll(List<UserConsent> consents);

    /** 타입별 가장 최근 행만 돌려준다. 한 번도 동의를 남기지 않은 타입은 결과에 없다. */
    List<UserConsent> findLatestByUserId(UUID userId);
}
