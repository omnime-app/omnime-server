package com.jaeychoi.omnime.domain.admin.marketing;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 요청 자체가 틀렸다 — 제목·본문이 비었거나 길거나, 중복 방지 열쇠가 없다. 고쳐서 다시 보내면 통과하므로 400이다.
 * 무엇이 틀렸는지는 {@link #code()}로 가른다. 화면이 칸 옆에 무엇을 띄울지가 달라서다.
 */
public class InvalidMarketingPushException extends DomainException {

    private final String code;

    public InvalidMarketingPushException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
