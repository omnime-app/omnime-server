package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 광고성 푸시의 대상 좁히기. 수신 동의한 사람 가운데서 <b>더 좁히기만</b> 한다 — 동의·기기·야간 조건은 그대로다.
 *
 * <ul>
 *   <li><b>앱 버전</b>({@code appVersionMin}·{@code appVersionMax}, 둘 다 포함) — 그 사람이 마지막으로 보낸 앱 이벤트의
 *       버전이다. 앱 이벤트는 1.10.0 이상 빌드부터 쌓이므로, 이벤트가 없어 버전을 모르는 사람은 버전 조건이 하나라도
 *       있으면 <b>빠진다.</b> 모르는 버전을 조건에 맞는다고 치면 "1.12 이상에게만"이 옛 앱에도 나간다.
 *   <li><b>마지막 사용일</b> — 서버가 인증된 요청을 받은 마지막 UTC 날짜({@code user_daily_activity})다. 쓴 지 지난 날 수는
 *       오늘(UTC)에서 그 날짜를 뺀 값이다. {@code activeWithinDays}=N이면 지난 날 수가 N보다 작은 사람(오늘 포함 N일 안에 쓴
 *       사람), {@code inactiveForDays}=N이면 N 이상인 사람(N일 넘게 안 쓴 사람)이다. 기록이 없는 사람은 안 쓴 사람이다. 둘을
 *       함께 주면 그 사이(N일 넘게 안 썼지만 M일 안에는 쓴 사람)다.
 * </ul>
 *
 * <p>말이 안 되는 조건은 400으로 막는다 — 버전 꼴이 틀림, 최소가 최대보다 높음, 날 수가 1~{@value #MAX_DAYS} 밖, 두 날 수가
 * 겹치는 구간이 없음. 화면이 막는다고 서버가 믿지 않는다.
 */
public record MarketingAudienceFilter(
        String appVersionMin, String appVersionMax, Integer activeWithinDays, Integer inactiveForDays) {

    /** 좁히지 않는다. 지금까지의 대상과 같다. */
    public static final MarketingAudienceFilter NONE = new MarketingAudienceFilter(null, null, null, null);

    /** 십 년. 마지막 사용일 기록은 그보다 오래되지 않았다. */
    public static final int MAX_DAYS = 3650;

    /** 앱 버전 정책과 같은 꼴이다. 빈 자리는 0으로 읽는다. */
    private static final Pattern VERSION = Pattern.compile("\\d{1,4}(\\.\\d{1,4}){0,2}");

    public MarketingAudienceFilter {
        appVersionMin = version(appVersionMin);
        appVersionMax = version(appVersionMax);
        if (appVersionMin != null && appVersionMax != null && compare(appVersionMin, appVersionMax) > 0) {
            throw new InvalidMarketingPushException(
                    "APP_VERSION_RANGE_EMPTY",
                    "appVersionMin " + appVersionMin + " is above appVersionMax " + appVersionMax);
        }
        days(activeWithinDays, "activeWithinDays");
        days(inactiveForDays, "inactiveForDays");
        if (activeWithinDays != null && inactiveForDays != null && inactiveForDays >= activeWithinDays) {
            throw new InvalidMarketingPushException(
                    "ACTIVITY_RANGE_EMPTY",
                    "inactiveForDays " + inactiveForDays + " must be below activeWithinDays " + activeWithinDays);
        }
    }

    public boolean narrows() {
        return !equals(NONE);
    }

    /** 이 사람이 조건에 맞는지. {@code today}는 UTC 날짜다. */
    boolean matches(MarketingAudienceRepository.Candidate candidate, LocalDate today) {
        return matchesVersion(candidate.appVersion()) && matchesActivity(candidate.lastActiveDay(), today);
    }

    /** 감사 로그 한 줄에 붙이는 조건. 좁히지 않았으면 빈 글이다. */
    String describe() {
        List<String> parts = new ArrayList<>();
        if (appVersionMin != null) {
            parts.add("appVersionMin=" + appVersionMin);
        }
        if (appVersionMax != null) {
            parts.add("appVersionMax=" + appVersionMax);
        }
        if (activeWithinDays != null) {
            parts.add("activeWithinDays=" + activeWithinDays);
        }
        if (inactiveForDays != null) {
            parts.add("inactiveForDays=" + inactiveForDays);
        }
        return String.join(" ", parts);
    }

    private boolean matchesVersion(String appVersion) {
        if (appVersionMin == null && appVersionMax == null) {
            return true;
        }
        if (appVersion == null || !VERSION.matcher(appVersion).matches()) {
            return false;
        }
        return (appVersionMin == null || compare(appVersion, appVersionMin) >= 0)
                && (appVersionMax == null || compare(appVersion, appVersionMax) <= 0);
    }

    private boolean matchesActivity(LocalDate lastActiveDay, LocalDate today) {
        if (activeWithinDays == null && inactiveForDays == null) {
            return true;
        }
        if (lastActiveDay == null) {
            return activeWithinDays == null;
        }
        long idle = ChronoUnit.DAYS.between(lastActiveDay, today);
        return (activeWithinDays == null || idle < activeWithinDays)
                && (inactiveForDays == null || idle >= inactiveForDays);
    }

    private static String version(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String stripped = value.strip();
        if (!VERSION.matcher(stripped).matches()) {
            throw new InvalidMarketingPushException(
                    "APP_VERSION_INVALID", "app versions must look like 1.12.0: " + stripped);
        }
        return stripped;
    }

    private static void days(Integer value, String field) {
        if (value != null && (value < 1 || value > MAX_DAYS)) {
            throw new InvalidMarketingPushException(
                    "ACTIVITY_DAYS_INVALID", field + " must be between 1 and " + MAX_DAYS + ": " + value);
        }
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
