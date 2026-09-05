package com.jaeychoi.omnime.domain.admin.notice;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 콘솔의 공지 목록. <b>페이지 번호로 넘긴다</b> — 게시판이라 "몇 쪽 중 몇 쪽"과 총 건수가 보여야
 * 하고, 커서로는 그 둘을 말할 수 없다.
 *
 * <p>감사 로그를 남기지 않는다. 목록에는 본문이 없고 공지는 원래 모두에게 공개되는 글이라, 읽은
 * 것을 기록해서 지킬 것이 없다 — 문의 목록과 갈리는 지점이 이것이다.
 */
@RequiredArgsConstructor
public class ListAdminNotices {

    private final AdminNoticeRepository notices;

    public PageResult<AdminNoticeSummary> list(PageRequest pageRequest) {
        return notices.findPage(pageRequest);
    }
}
