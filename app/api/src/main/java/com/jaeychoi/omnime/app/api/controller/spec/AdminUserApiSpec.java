package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminUserController.AdminUserDetailResponse;
import com.jaeychoi.omnime.app.api.controller.AdminUserController.AdminUserSummaryResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminUserApiSpec {

    @Operation(
            summary = "회원 목록",
            description =
                    """
                    닉네임으로만 좁힌다. 이메일로 찾지 않는 이유는 검색어 자체가 원문 유출 경로가 되기 때문이다.
                    이메일은 서버가 가려서 내려보내고(ja****@gmail.com), 원문을 주는 경로는 없다.
                    lastActiveAt은 앱을 연 시각이 아니라 일정을 넣거나 고친 시각이다.
                    한 페이지는 최대 50건이며 그보다 큰 size는 잘린다. 내보내기 경로는 없다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    CursorPage<AdminUserSummaryResponse> list(Jwt admin, String q, String cursor, Integer size);

    @Operation(
            summary = "회원 상세",
            description =
                    """
                    **이 조회는 감사 로그(VIEW_USER)를 남긴다.** 남의 개인정보를 연 순간이기 때문이다.
                    목록 조회는 남기지 않는다 — 페이지를 넘길 때마다 쌓이면 정작 열람 기록이 묻힌다.
                    등급은 토큰이 아니라 요청마다 다시 읽은 계정에서 판단한다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 회원이 없다. 탈퇴한 회원도 여기로 온다")
    AdminUserDetailResponse detail(Jwt admin, UUID id, HttpServletRequest request);
}
