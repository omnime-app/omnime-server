package com.jaeychoi.omnime.domain.theme;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 앱에 내려 주는 테마 목록.
 *
 * <p><b>{@code version}은 목록 내용으로 만든다.</b> 앱은 가진 목록의 version을 보내 "바뀌었나"만 묻고, 같으면
 * 서버는 본문 없이 답한다. 내용에서 만들기 때문에 테마를 더하거나 색 하나만 고쳐도 저절로 바뀌고, 사람이
 * 번호를 올리는 것을 잊을 일이 없다.
 */
public record ThemeCatalog(List<ColorTheme> themes, String version) {

    /**
     * 목록의 형식. 색 칸을 더하거나 뜻을 바꾸면 올린다. 앱은 자기가 읽을 줄 아는 형식보다 높으면 받은 목록을
     * 쓰지 않고 앱에 들어 있는 테마를 쓴다.
     */
    public static final int FORMAT_VERSION = 1;

    public static ThemeCatalog of(List<ColorTheme> themes) {
        return new ThemeCatalog(List.copyOf(themes), versionOf(themes));
    }

    private static String versionOf(List<ColorTheme> themes) {
        StringBuilder canonical = new StringBuilder().append(FORMAT_VERSION);
        for (ColorTheme theme : themes) {
            canonical.append('|').append(theme);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
