package com.jaeychoi.omnime.domain.notice;

/**
 * 글 한 토막. 굵기와 링크가 같은 글자끼리 묶인다. 줄 바꿈은 {@code text} 안의 {@code \n}이다.
 *
 * @param link 누르면 열 주소. 없으면 {@code null}. {@code http}·{@code https}만 온다.
 */
public record NoticeSpan(String text, boolean bold, String link) {}
