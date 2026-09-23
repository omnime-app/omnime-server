package com.jaeychoi.omnime.domain.appversion;

import java.util.Locale;
import java.util.Optional;

import lombok.RequiredArgsConstructor;

/** 앱이 켜질 때 묻는 정책. 플랫폼 이름은 대소문자를 가리지 않는다. */
@RequiredArgsConstructor
public class GetAppVersionPolicy {

    private final AppVersionPolicyRepository policies;

    public Optional<AppVersionPolicy> of(String platform) {
        return policies.find(platform.toLowerCase(Locale.ROOT));
    }
}
