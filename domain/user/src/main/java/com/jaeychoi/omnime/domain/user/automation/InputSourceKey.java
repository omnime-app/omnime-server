package com.jaeychoi.omnime.domain.user.automation;

import java.util.Locale;

/**
 * AI 해석 입력이 어디서 왔는지를 가리키는 열린 키. 연동 제공자는 이미 데이터라
 * ({@code integration_providers} 테이블의 행) 새 제공자가 늘 때 이 모듈이 바뀌지 않아야 한다. 그래서
 * 닫힌 enum이 아니라 문자열 값 객체다.
 *
 * <p>값은 항상 소문자이고 공백이 없다. 어떤 경로로 만들어도 같은 출처가 같은 키가 되도록 생성자에서
 * 정규화한다 — 클라이언트가 {@code "SLACK"}을 보내든 {@code "slack"}을 보내든 한 행을 가리킨다.
 *
 * <p>이 키가 실재하는 제공자인지는 여기서 알 수 없다. {@code domain:user}는 연동 카탈로그를 모르므로
 * 검증은 두 모듈을 함께 아는 {@code app:api}가 한다.
 */
public record InputSourceKey(String value) {

    public InputSourceKey {
        if (value == null) {
            throw new InvalidInputSourceKeyException(null);
        }
        String normalized = value.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new InvalidInputSourceKeyException(value);
        }
        value = normalized;
    }

    /** 앱에서 곧바로 넣은 입력의 출처. {@code "text"} {@code "image"}가 된다. */
    public static InputSourceKey direct(DirectInputKind kind) {
        return new InputSourceKey(kind.name());
    }

    /** 앱이 스스로 만드는 출처. {@code "share"} {@code "voice"}가 된다. */
    public static InputSourceKey appOrigin(AppOriginKind kind) {
        return new InputSourceKey(kind.name());
    }

    /** 연동 제공자 키나 그 밖의 출처. {@code "slack"} {@code "gmail"} … */
    public static InputSourceKey of(String key) {
        return new InputSourceKey(key);
    }
}
