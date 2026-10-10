package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminWithdrawalFeedbackApiSpec {

    @Operation(
            summary = "탈퇴 사유",
            description =
                    """
                    기간 안에 사유를 남기고 탈퇴한 줄. from·to는 ISO-8601 시각이고 from은 들고 to는 들지 않는다(다른 운영 지표와 같다) —
                    하루의 경계는 콘솔이 운영자 시간대로 정해 보낸다. 마지막 날까지 보려면 to에 그다음 날 0시를 보낸다. 둘 다 비우면 최근 30일,
                    한쪽만 비우면 to는 지금·from은 to의 30일 전. 기간은 92일까지.
                    counts는 기간 전체의 사유별 수로 사유 다섯 개(NOT_USING·INCONVENIENT·MISSING_FEATURE·SWITCHING_APP·OTHER)가 늘 다 있고
                    없는 사유는 0이다. total은 그 합이다. items는 새것부터 limit개(기본 20·최대 50) — userId는 유예가 끝나 계정이 익명화되면
                    비고, restoredAt은 유예 안에 복구했을 때만 있다. <b>사용자가 쓴 글은 싣지 않는다</b> — hasDetail은 OTHER에 글을 적었는지만
                    말하고, 글은 GET /admin/v1/withdrawal-feedback/{id}로 읽는다. nextCursor를 다음 요청의 cursor로 넘기고, 마지막 페이지면
                    비어 있다. 사유 없이 탈퇴한 사람(1.11.0 앱)은 줄이 없다. VIEWER 이상, 감사 로그를 남기지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "from이 to보다 늦거나 기간이 92일을 넘는다, limit이 1보다 작다")
    WithdrawalFeedbackPage list(Jwt admin, Instant from, Instant to, String cursor, Integer limit);

    @Operation(
            summary = "탈퇴 사유 상세",
            description = "한 줄과 \"기타\"에 적은 글(detail, 없으면 비어 있다). VIEWER 이상, 열 때마다 감사 로그"
                    + "(VIEW_WITHDRAWAL_FEEDBACK, 대상 withdrawal_feedback)를 남긴다 — 사용자가 쓴 글을 읽는 유일한 자리다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 탈퇴 사유가 없다")
    AdminWithdrawalFeedback detail(Jwt admin, UUID id, HttpServletRequest request);
}
