package com.jaeychoi.omnime.domain.user.automation;

import java.util.Optional;
import java.util.UUID;

public interface AutomationSettingsRepository {

    Optional<AutomationSettings> findByUserId(UUID userId);

    /** 최초 설정이든 변경이든 이 메서드 하나로 저장한다(upsert). */
    AutomationSettings save(AutomationSettings settings);

    /**
     * 기본 설정과 출처별 재정의를 함께 지운다. 없는 사용자에 대해서는 조용히 아무 일도 하지 않는다.
     *
     * <p>둘을 따로 지우지 않는 이유는 {@link #save}와 같다 —— 재정의만 남으면 다음 조회가 기본값 위에
     * 남의 시절 재정의를 얹어 읽는다.
     */
    void deleteByUserId(UUID userId);
}
