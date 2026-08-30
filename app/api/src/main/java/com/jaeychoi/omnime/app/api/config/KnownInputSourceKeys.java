package com.jaeychoi.omnime.app.api.config;

import java.util.Arrays;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.user.automation.DirectInputKind;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 클라이언트가 보낸 출처 키가 실재하는지 확인하고 {@link InputSourceKey}로 옮긴다.
 *
 * <p>{@code domain:user}는 키가 열려 있는 대신 그 키가 실재하는 제공자인지 알지 못한다 — 연동 카탈로그는
 * {@code domain:integration}에 있고 도메인끼리는 서로를 모른다. 두 모듈을 함께 아는 곳은
 * {@code app:api}뿐이라 검증이 여기 있다.
 *
 * <p>연동 카탈로그에 있는 키이거나 직접 입력({@link DirectInputKind})이면 받는다. 아직 연결할 수 없는
 * 제공자({@code available = false})도 받는다 — 연결하기 전에 자동화 모드를 미리 정해 두는 것은 막을
 * 이유가 없고, 여기서 막으면 제공자를 여는 순간 사용자의 설정이 조용히 사라진다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class KnownInputSourceKeys {

    private final IntegrationProviderRepository providers;

    /**
     * 대소문자와 공백은 무시한다. iOS가 enum 시절의 대문자({@code "WEBEX"})를 그대로 보내고 있어
     * 정규화 없이는 멀쩡한 요청이 400이 된다.
     */
    public InputSourceKey resolve(String rawKey) {
        InputSourceKey key = InputSourceKey.of(rawKey);
        if (isDirectInput(key) || providers.findByKey(key.value()).isPresent()) {
            return key;
        }
        throw new UnknownInputSourceKeyException(key.value());
    }

    private static boolean isDirectInput(InputSourceKey key) {
        return Arrays.stream(DirectInputKind.values())
                .anyMatch(kind -> InputSourceKey.direct(kind).equals(key));
    }
}
