package com.jaeychoi.omnime.domain.support.ops;

import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseKind;

/** 운영 채널. 문의와 신고는 다른 방에 올라간다 — 어느 방인지는 어댑터가 종류로 정한다. */
public interface OpsChannel {

    /** @return 올린 메시지의 자리. 올리지 못했으면 비어 있다(다시 올리지 않는다) */
    Optional<String> post(CaseKind kind, OpsCaseView view);

    /** 올린 메시지를 고친다(처리한 뒤 버튼을 거두는 등). 실패해도 건의 상태는 그대로다. */
    void update(String messageRef, OpsCaseView view);

    /** 올린 메시지 아래 스레드에 덧붙인다(조사 결과). 스레드가 없으면 연다. 실패해도 건의 상태는 그대로다. */
    void thread(String messageRef, OpsCaseView view);
}
