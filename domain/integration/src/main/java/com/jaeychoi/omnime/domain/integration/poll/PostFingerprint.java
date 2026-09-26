package com.jaeychoi.omnime.domain.integration.poll;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 글 본문의 지문. 밴드는 고친 시각도 버전도 주지 않아 "고쳤는가"는 본문을 견줘야 안다. 본문을 통째로
 * 들고 있지 않으려고 SHA-256만 남긴다.
 *
 * <p>줄 끝 공백과 줄바꿈 모양은 지문에 넣지 않는다 — 제공자가 표기만 바꿔 보내도 모든 글이 고친 글로
 * 올라오면 같은 공지가 다시 해석된다.
 */
final class PostFingerprint {

    /** 외부 메시지 id에 붙이는 길이. 같은 글의 판을 가르는 데는 64비트면 넉넉하다. */
    static final int ID_SUFFIX_LENGTH = 16;

    private PostFingerprint() {}

    static String of(String text) {
        String normalized =
                text == null ? "" : text.replace("\r\n", "\n").strip().replaceAll("[ \\t]+\\n", "\n");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", impossible);
        }
    }

    static String messageId(String externalPostId, String fingerprint) {
        return externalPostId + "#" + fingerprint.substring(0, ID_SUFFIX_LENGTH);
    }
}
