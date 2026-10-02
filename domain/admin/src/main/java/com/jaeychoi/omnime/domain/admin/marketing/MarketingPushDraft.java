package com.jaeychoi.omnime.domain.admin.marketing;

/**
 * 운영자가 입력한 광고성 푸시의 제목과 본문. <b>입력한 그대로다</b> — 규정이 요구하는 머리말과 꼬리말은 여기서 붙여
 * 내보내고({@link #finalTitle}, {@link #finalBody}) 저장은 입력한 값으로 한다.
 *
 * <p>머리말·꼬리말을 운영자가 쓰게 두지 않는 이유는 정보통신망법이다. 광고성 정보는 제목 앞에 "(광고)"를, 본문에
 * 수신거부 방법을 밝혀야 하고, 빠뜨리면 그 한 통이 위반이다. 입력 칸에 맡기면 언젠가 빠진다 — 그래서 서버가 붙이고
 * 지울 길을 두지 않는다.
 *
 * <p>글자 수 상한은 <b>입력한 부분</b>에만 건다. 잠금 화면에서 잘리지 않는 정도로 정한 값이고(2026-10-02 기획),
 * 머리말·꼬리말은 늘 같은 길이라 운영자가 줄일 수 없다. 글자는 코드 포인트로 센다 — 이모지 하나가 둘로 세어지면
 * 화면이 허락한 문구를 서버가 튕긴다.
 */
public record MarketingPushDraft(String title, String body) {

    public static final int TITLE_MAX_LENGTH = 40;
    public static final int BODY_MAX_LENGTH = 120;

    /** 규정이 요구하는 머리말. 공백까지 고정이다. */
    public static final String AD_PREFIX = "(광고) ";

    /** 규정이 요구하는 수신거부 방법. 앱에서 실제로 끄는 자리를 가리킨다. */
    public static final String OPT_OUT_SUFFIX = "\n수신거부: 설정 › 알림";

    public MarketingPushDraft {
        title = checked(title, TITLE_MAX_LENGTH, "TITLE_BLANK", "TITLE_TOO_LONG", "title");
        body = checked(body, BODY_MAX_LENGTH, "BODY_BLANK", "BODY_TOO_LONG", "body");
    }

    public String finalTitle() {
        return finalTitleOf(title);
    }

    public String finalBody() {
        return finalBodyOf(body);
    }

    /**
     * 이미 접수한 문구의 나갈 모양. 다시 검사하지 않는다 — 상한이 나중에 줄어도 지난 기록과 보내던 캠페인이 그 때문에
     * 깨지면 안 된다. 검사는 접수할 때 한 번이다.
     */
    static String finalTitleOf(String acceptedTitle) {
        return AD_PREFIX + acceptedTitle;
    }

    static String finalBodyOf(String acceptedBody) {
        return acceptedBody + OPT_OUT_SUFFIX;
    }

    /** 앞뒤 공백은 걷어 낸다. 공백만 있는 제목은 비어 있는 것이다 — 잠금 화면에 "(광고) "만 뜬다. */
    private static String checked(String value, int max, String blankCode, String tooLongCode, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidMarketingPushException(blankCode, field + " must not be blank");
        }
        String stripped = value.strip();
        int length = stripped.codePointCount(0, stripped.length());
        if (length > max) {
            throw new InvalidMarketingPushException(
                    tooLongCode, field + " must be at most " + max + " characters: " + length);
        }
        return stripped;
    }
}
