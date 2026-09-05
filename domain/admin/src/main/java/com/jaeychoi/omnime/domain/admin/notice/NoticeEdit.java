package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;

/**
 * 공지 수정. <b>{@code null}은 "그대로 두기"다.</b> 화면이 고친 칸만 보내면 나머지는 건드려지지
 * 않는다 — 전체를 보내게 하면 두 관리자가 같은 공지를 열어 두었을 때 나중 저장이 앞의 수정을 통째로
 * 되돌린다.
 */
public record NoticeEdit(String title, String content, Boolean pinned, Instant publishedAt) {

    /** 아무것도 바꾸지 않는 수정은 요청 자체가 잘못된 것이다. */
    public boolean changesNothing() {
        return title == null && content == null && pinned == null && publishedAt == null;
    }
}
