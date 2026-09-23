package com.jaeychoi.omnime.domain.appversion;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 버전 정책 보기·고치기. 저장하면 다음에 앱이 켜지거나 앞으로 돌아올 때 적용된다 — 서버를 다시 띄우지 않는다.
 *
 * <p><b>최소를 올리는 것은 되돌리기 전까지 그 아래 앱을 모두 막는다.</b> 새 버전이 스토어에 나간 뒤에 올린다. 확인은
 * 콘솔이 한 번 더 받고, 여기서는 모양과 순서만 본다.
 */
@RequiredArgsConstructor
public class ManageAppVersionPolicies {

    private final AppVersionPolicyRepository policies;
    private final AppVersionPolicyChangeLog changeLog;

    public List<AppVersionPolicy> list() {
        return policies.findAll();
    }

    public AppVersionPolicy edit(
            UUID adminId, String platform, String minimumVersion, String latestVersion, String ip) {
        String key = platform.toLowerCase(Locale.ROOT);
        AppVersionPolicy.requireValid(key, minimumVersion, latestVersion);
        if (!policies.update(key, minimumVersion, latestVersion)) {
            throw new AppVersionPolicyNotFoundException(key);
        }
        changeLog.edited(adminId, key, ip);
        return policies.find(key).orElseThrow(() -> new AppVersionPolicyNotFoundException(key));
    }
}
