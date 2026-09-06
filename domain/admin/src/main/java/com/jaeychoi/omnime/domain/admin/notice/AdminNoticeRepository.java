package com.jaeychoi.omnime.domain.admin.notice;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 콘솔이 보는 공지. 사용자용 조회({@code domain:notice})와 갈라 둔 이유는 <b>보는 범위가 다르기
 * 때문이다</b> — 그쪽은 발행된 것만 보지만 여기는 예약된 것도 보아야 한다. 도메인끼리는 서로를
 * 알지 못하므로 읽기 모델과 포트를 각자 든다.
 */
public interface AdminNoticeRepository {

    /** 발행 여부를 가리지 않는다. 고정 우선, 그다음 발행일 최신순. */
    PageResult<AdminNoticeSummary> findPage(PageRequest pageRequest);

    Optional<AdminNoticeDetail> findDetail(UUID noticeId);

    AdminNoticeDetail insert(UUID noticeId, NoticeDraft draft);

    /** 준 칸만 바꾼다. 없는 공지면 빈 값이다. */
    Optional<AdminNoticeDetail> update(UUID noticeId, NoticeEdit edit);

    /** 지워진 행이 있으면 {@code true}. 없는 것을 지워 달라는 요청과 가르는 자리다. */
    boolean deleteById(UUID noticeId);
}
