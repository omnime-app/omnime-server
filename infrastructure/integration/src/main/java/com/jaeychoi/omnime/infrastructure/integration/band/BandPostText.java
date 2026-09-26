package com.jaeychoi.omnime.infrastructure.integration.band;

import java.util.regex.Pattern;

/**
 * 밴드 글 본문을 AI가 읽을 글자로 바꾼다.
 *
 * <p>본문에는 밴드 표기가 섞여 온다. 문서 예: {@code <band:refer user_key="abcde">user name</band:refer>},
 * {@code <band:hashtag>#food</band:hashtag>}. 문서는 "HTML 태그는 (해당하면) 이스케이프된다"고 하므로
 * {@code &lt;band:refer…&gt;}로 올 수도 있다 — 먼저 풀고 나서 걷는다.
 *
 * <ul>
 *   <li>refer·hashtag는 안의 글자(이름, #태그)만 남긴다. "@민수 님 내일 3시"에서 이름이 빠지면 누구 일인지 사라진다
 *   <li>attachment는 통째로 뺀다. 첨부를 가리키는 표시일 뿐 읽을 글이 아니다
 *   <li>그 밖의 {@code band:} 태그는 껍데기만 걷는다 — 모르는 태그 때문에 글이 사라지지 않게
 * </ul>
 */
final class BandPostText {

    private static final Pattern ATTACHMENT = Pattern.compile(
            "<band:attachment\\b[^>]*/>|<band:attachment\\b[^>]*>.*?</band:attachment>", Pattern.DOTALL);
    private static final Pattern BAND_TAG = Pattern.compile("</?band:[a-z_]+\\b[^>]*>");

    private BandPostText() {}

    static String clean(String content) {
        if (content == null) {
            return "";
        }
        String unescaped = content.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&");
        String withoutAttachments = ATTACHMENT.matcher(unescaped).replaceAll("");
        return BAND_TAG.matcher(withoutAttachments).replaceAll("").strip();
    }
}
