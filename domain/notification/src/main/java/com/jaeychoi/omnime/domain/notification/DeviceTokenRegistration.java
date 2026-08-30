package com.jaeychoi.omnime.domain.notification;

/**
 * 기기가 올린 등록 요청. {@code environment}는 비어 있을 수 있고, 그때는 서버 설정의 기본 환경을 쓴다
 * ({@link RegisterDeviceToken}). 이미 배포된 앱이 환경을 보내지 않아도 등록이 실패하지 않게 하기 위한
 * 자리다.
 */
public record DeviceTokenRegistration(
        String token, DevicePlatform platform, PushProvider provider, PushEnvironment environment) {

    /** 컬럼 길이와 같다. APNs 토큰은 64자, FCM은 그보다 길지만 이 상한 안이다. */
    private static final int MAX_TOKEN_LENGTH = 512;

    public DeviceTokenRegistration {
        if (token == null || token.isBlank()) {
            throw new InvalidDeviceTokenException("token is blank");
        }
        token = token.strip();
        if (token.length() > MAX_TOKEN_LENGTH) {
            // 길이만 알린다. 값을 실으면 예외 메시지를 타고 로그로 나간다.
            throw new InvalidDeviceTokenException("token is longer than " + MAX_TOKEN_LENGTH + " characters");
        }
        if (platform == null) {
            throw new InvalidDeviceTokenException("platform is missing");
        }
        if (provider == null) {
            throw new InvalidDeviceTokenException("provider is missing");
        }
    }

    /** 환경을 보내지 않은 요청에 서버 기본값을 채운다. 보낸 요청은 그대로 둔다. */
    DeviceTokenRegistration withEnvironmentOrDefault(PushEnvironment defaultEnvironment) {
        return environment != null ? this : new DeviceTokenRegistration(token, platform, provider, defaultEnvironment);
    }
}
