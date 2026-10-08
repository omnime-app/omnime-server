package com.jaeychoi.omnime.domain.moderation.word;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 다른 사람에게 보이는 글에 금칙어가 들어 있다. HTTP 422 {@code CONTENT_NOT_ALLOWED}이고 {@code details}에 어느 칸인지 싣는다 — 앱이 그
 * 칸 아래에 "쓸 수 없는 말이 들어 있어요"를 띄운다. 어느 낱말에 걸렸는지는 알리지 않는다(낱말 목록을 캐내는 길이 된다).
 */
public class ContentNotAllowedException extends DomainException {

    private final String field;

    public ContentNotAllowedException(String field) {
        super("The " + field + " contains words that are not allowed");
        this.field = field;
    }

    /** 요청 본문의 칸 이름 — {@code name}, {@code description}, {@code nickname}, {@code title}. */
    public String field() {
        return field;
    }
}
