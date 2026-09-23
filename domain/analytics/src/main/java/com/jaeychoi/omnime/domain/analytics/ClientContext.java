package com.jaeychoi.omnime.domain.analytics;

/**
 * 이벤트를 보낸 기기가 무엇인가.
 *
 * <p>이 값들을 이벤트 본체에서 떼어 둔 이유는 성격이 다르기 때문이다. 이벤트는 "무엇을 눌렀나"이고
 * 이것은 "누른 자리가 어떤 환경인가"다 — 같은 버튼의 이탈률이 OS 버전이나 앱 버전에 따라 갈리는지가
 * 이 값들로만 읽힌다.
 *
 * <p>{@code appVersion}만 없을 수 있다. 클라이언트가 번들에서 읽는 값이라 읽지 못하는 경우가 있고,
 * 그때 이벤트 자체를 버리는 것보다 버전 없이 세는 편이 낫다.
 *
 * <p>{@code appBuild}(번들의 빌드 번호)와 {@code deviceClass}({@code phone}·{@code pad})는 나중에
 * 더해졌다. 그 전 빌드는 보내지 않으므로 없을 수 있다. 같은 버전을 빌드만 바꿔 다시 올리는 일이 있어
 * 버전만으로는 어느 빌드의 숫자인지 가릴 수 없고, 아이패드의 넓은 화면은 계측이 따로 갈라진다.
 *
 * <p><b>두 값은 목록으로 거르지 않고 길이만 자른다.</b> 이벤트 이름과 같은 이유다 — 기기 종류가 하나
 * 늘 때마다 서버를 배포해야 한다면 그 사이의 이벤트가 버려진다. 자르는 이유는 칸의 길이를 넘는 값
 * 하나가 배치 전체의 저장을 깨뜨리지 않게 하기 위해서다.
 */
public record ClientContext(
        String appVersion, String osVersion, String locale, String timezone, String appBuild, String deviceClass) {

    public static final int MAX_APP_BUILD_LENGTH = 32;
    public static final int MAX_DEVICE_CLASS_LENGTH = 16;

    public ClientContext {
        appBuild = clip(appBuild, MAX_APP_BUILD_LENGTH);
        deviceClass = clip(deviceClass, MAX_DEVICE_CLASS_LENGTH);
    }

    public static ClientContext unknown() {
        return new ClientContext(null, null, null, null, null, null);
    }

    private static String clip(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
