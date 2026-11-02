package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.domain.admin.inbox.InboxItem;
import com.jaeychoi.omnime.domain.admin.inbox.InboxView;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminInboxApiSpec {

    @Operation(
            summary = "처리함 목록",
            description =
                    """
                    문의·신고의 운영 건(support_cases)을 한곳에. view=OPEN(기본 — TRIAGING·AWAITING·DECIDING·INVESTIGATING)은 오래 기다린
                    차례(createdAt 오름), view=CLOSED(AUTO_REPLIED·CONFIRMED·DISMISSED)는 최근 차례(createdAt 내림)다. state를 주면 그 상태만
                    보고 차례는 그 상태가 든 칸을 따른다(view는 무시). kind로 INQUIRY·REPORT 하나만. 커서로 넘긴다(nextCursor를 cursor로) —
                    한 장은 기본 30, 최대 50.
                    줄마다 caseId·kind·state·topic·ownerId, 문의면 inquiryId·inquiryCategory·answeredVia(답한 길 CONSOLE·OPS·AUTO, 답한
                    문의만), 신고면 targetType·targetId·pendingReports(그 대상의 처리 대기 신고 수), decision(누른 마무리 버튼), opsPost(운영
                    채널 게시 — NOT_ATTEMPTED·POSTING·POSTED·FAILED, FAILED는 올리려 했는데 메시지가 남지 않아 운영 채널에서 안 보이는 건),
                    autoReplyNeedsReview("자동 답 검토 필요" — 자동으로 답한 뒤 24시간 안에 같은 회원이 또 문의함. 문의는 답 한 번으로 닫혀
                    고쳐 보낼 길은 없고 표시만), createdAt·updatedAt·closedAt·waitedSeconds(열린 건은 지금까지, 닫힌 건은 닫힐 때까지).
                    신고의 답한 길은 저장하지 않아 answeredVia가 null이다. 글(문의 제목·본문·판단 까닭·초안)은 싣지 않는다 — 내용은 문의·신고
                    상세와 그 운영 건에서 본다. 이 조회는 감사 로그를 남기지 않는다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 view·state·kind, 또는 size가 1보다 작음")
    CursorPage<InboxItem> list(InboxView view, CaseState state, CaseKind kind, String cursor, Integer size);
}
