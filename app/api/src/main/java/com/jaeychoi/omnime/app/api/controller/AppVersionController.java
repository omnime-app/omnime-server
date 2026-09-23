package com.jaeychoi.omnime.app.api.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AppVersionApiSpec;
import com.jaeychoi.omnime.domain.appversion.GetAppVersionPolicy;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 켜질 때 묻는 버전 정책. 인증 없이 열려 있다({@code SecurityConfiguration}의 {@code /v1/app-versions/*}) —
 * 로그인 화면에서도 막을 수 있어야 하고, 누구에게나 같은 값이다. 값은 관리 콘솔이 고친다.
 *
 * <p><b>서버가 막지 않는다.</b> 판정은 앱이 한다. 서버가 요청마다 버전을 보고 거절하면 이미 나간 옛 앱은 그
 * 거절을 "서버 오류"로만 읽는다 — 이 응답을 이해하는 앱에게만 업데이트 화면을 그릴 수 있다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/app-versions")
public class AppVersionController implements AppVersionApiSpec {

    private final GetAppVersionPolicy getAppVersionPolicy;

    @Override
    @GetMapping("/{platform}")
    public ResponseEntity<AppVersionResponse> policy(@PathVariable String platform) {
        return getAppVersionPolicy
                .of(platform)
                .map(policy ->
                        ResponseEntity.ok(new AppVersionResponse(policy.minimumVersion(), policy.latestVersion())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    public record AppVersionResponse(String minimumVersion, String latestVersion) {}
}
