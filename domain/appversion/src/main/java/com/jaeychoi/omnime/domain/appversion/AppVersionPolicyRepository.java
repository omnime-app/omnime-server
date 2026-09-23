package com.jaeychoi.omnime.domain.appversion;

import java.util.List;
import java.util.Optional;

public interface AppVersionPolicyRepository {

    Optional<AppVersionPolicy> find(String platform);

    List<AppVersionPolicy> findAll();

    /** 그 플랫폼의 행이 없으면 거짓. 행을 새로 만들지 않는다. */
    boolean update(String platform, String minimumVersion, String latestVersion);
}
