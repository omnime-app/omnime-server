package com.jaeychoi.omnime.domain.appversion;

import java.time.Instant;
import java.util.regex.Pattern;

/**
 * 한 플랫폼의 앱 버전 정책. {@code minimumVersion}보다 낮은 앱은 업데이트 화면으로 막히고, {@code latestVersion}보다
 * 낮은 앱은 새 버전이 있다는 안내를 한 번 받는다.
 *
 * <p><b>관리 콘솔에서 바꾼다.</b> 배포마다 바뀌는 값이라 서버 설정(재시작)에 두지 않는다 — 비밀도 아니다.
 * 앱은 켤 때마다 묻으므로 저장하는 순간 적용된다.
 *
 * <p>버전은 {@code 1}, {@code 1.6}, {@code 1.6.1} 꼴이고 빈 자리는 0으로 읽는다. 최소가 최신보다 높으면 받지 않는다 —
 * 모든 앱이 막히는데 안내할 새 버전은 없는 상태가 된다.
 */
public record AppVersionPolicy(String platform, String minimumVersion, String latestVersion, Instant updatedAt) {

    private static final Pattern VERSION = Pattern.compile("\\d{1,4}(\\.\\d{1,4}){0,2}");

    /** 관리 콘솔이 보낸 값을 검사한다. 저장된 값을 읽을 때는 부르지 않는다 — 이미 이 검사를 지났다. */
    public static void requireValid(String platform, String minimumVersion, String latestVersion) {
        if (!isVersion(minimumVersion) || !isVersion(latestVersion)) {
            throw new InvalidAppVersionPolicyException(
                    platform, "versions must look like 1.6.1: " + minimumVersion + ", " + latestVersion);
        }
        if (compare(minimumVersion, latestVersion) > 0) {
            throw new InvalidAppVersionPolicyException(
                    platform, "minimum " + minimumVersion + " is above latest " + latestVersion);
        }
    }

    static boolean isVersion(String value) {
        return value != null && VERSION.matcher(value).matches();
    }

    /** 숫자로 비교한다. 글자로 비교하면 1.10이 1.9보다 작다. */
    static int compare(String left, String right) {
        int[] l = parts(left);
        int[] r = parts(right);
        for (int i = 0; i < 3; i++) {
            if (l[i] != r[i]) {
                return Integer.compare(l[i], r[i]);
            }
        }
        return 0;
    }

    private static int[] parts(String version) {
        String[] pieces = version.split("\\.");
        int[] parts = new int[3];
        for (int i = 0; i < pieces.length; i++) {
            parts[i] = Integer.parseInt(pieces[i]);
        }
        return parts;
    }
}
