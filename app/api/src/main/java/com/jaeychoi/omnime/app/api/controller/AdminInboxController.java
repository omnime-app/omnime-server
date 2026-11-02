package com.jaeychoi.omnime.app.api.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminInboxApiSpec;
import com.jaeychoi.omnime.domain.admin.inbox.InboxItem;
import com.jaeychoi.omnime.domain.admin.inbox.InboxView;
import com.jaeychoi.omnime.domain.admin.inbox.ListInbox;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 콘솔 처리함 — 문의와 신고의 운영 건을 한곳에서. 읽기뿐이라 VIEWER 이상이다(표시 없음 — {@link AdminRoleInterceptor}). 답하기·처리하기는 지금처럼
 * 문의·신고 끝점에서 한다.
 *
 * <p>상태와 종류를 열거로 받는다. 글자로 받으면 오타가 "맞는 것이 하나도 없는 빈 목록"으로 보이고, 콘솔이 그것을 밀린 건이 없는 것으로 그린다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/inbox")
public class AdminInboxController implements AdminInboxApiSpec {

    private final ListInbox listInbox;

    @Override
    @GetMapping
    public CursorPage<InboxItem> list(
            @RequestParam(required = false) InboxView view,
            @RequestParam(required = false) CaseState state,
            @RequestParam(required = false) CaseKind kind,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        return listInbox.list(
                view, state == null ? null : state.name(), kind == null ? null : kind.name(), cursor, size);
    }
}
