package com.jaeychoi.omnime.domain.policy;

import java.util.List;

public interface PolicyRepository {

    /** 해당 유형의 모든 버전. 시행 중 여부 판단과 정렬은 유스케이스가 한다. */
    List<Policy> findByType(PolicyType type);
}
