package com.jaeychoi.omnime.app.api.controller;

import java.util.Locale;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.AppVersionProperties;
import com.jaeychoi.omnime.app.api.controller.spec.AppVersionApiSpec;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 켜질 때 묻는 버전 정책. 인증 없이 열려 있다({@code SecurityConfiguration}의 {@code /v1/app-versions/*}) —
 * 로그인 화면에서도 막을 수 있어야 하고, 누구에게나 같은 값이다.
 *
 * <p><b>서버가 막지 않는다.</b> 판정은 앱이 한다. 서버가 요청마다 버전을 보고 거절하면 이미 나간 옛 앱은 그
 * 거절을 "서버 오류"로만 읽는다 — 이 응답을 이해하는 앱에게만 업데이트 화면을 그릴 수 있다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/app-versions")
public class AppVersionController implements AppVersionApiSpec {

    private final AppVersionProperties properties;

    @Override
    @GetMapping("/{platform}")
    public ResponseEntity<AppVersionResponse> policy(@PathVariable String platform) {
        AppVersionProperties.Platform policy = properties.platforms().get(platform.toLowerCase(Locale.ROOT));
        if (policy == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(new AppVersionResponse(policy.minimum(), policy.latest()));
    }

    public record AppVersionResponse(String minimumVersion, String latestVersion) {}
}
