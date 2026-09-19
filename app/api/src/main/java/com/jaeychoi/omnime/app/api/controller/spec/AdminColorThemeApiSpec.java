package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminColorThemeController.AdminColorThemeResponse;
import com.jaeychoi.omnime.app.api.controller.AdminColorThemeController.ColorThemeBody;
import com.jaeychoi.omnime.app.api.controller.AdminColorThemeController.ColorThemeCreateRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin Theme", description = "관리 콘솔의 컬러 테마 추가·수정")
public interface AdminColorThemeApiSpec {

    @Operation(
            summary = "테마 전체",
            description = "내린 것까지 모두 보여 줄 순서대로. 줄마다 글자 대비가 모자란 곳(contrastProblems)을 함께 준다. VIEWER 이상.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "관리자 권한 없음")
    List<AdminColorThemeResponse> list(@Parameter(hidden = true) Jwt admin);

    @Operation(summary = "테마 만들기", description = "OPERATOR 이상. 글자 대비가 모자라면 저장하지 않는다. CREATE_COLOR_THEME이 감사 로그에 남는다.")
    @ApiResponse(responseCode = "201", description = "만듦")
    @ApiResponse(responseCode = "400", description = "형식이 맞지 않음(id·색 #RRGGBB 등)")
    @ApiResponse(responseCode = "403", description = "OPERATOR 미만")
    @ApiResponse(responseCode = "409", description = "같은 id가 이미 있음")
    @ApiResponse(responseCode = "422", description = "글자 대비가 모자람(code UNREADABLE_THEME, message에 모자란 곳)")
    ResponseEntity<AdminColorThemeResponse> create(
            @Parameter(hidden = true) Jwt admin,
            ColorThemeCreateRequest request,
            @Parameter(hidden = true) HttpServletRequest httpRequest);

    @Operation(
            summary = "테마 고치기",
            description =
                    "id는 바꾸지 않고 나머지를 보낸 값으로 덮는다. 내리려면 published를 끈다(지우기는 없다). OPERATOR 이상. EDIT_COLOR_THEME이 남는다.")
    @ApiResponse(responseCode = "200", description = "고침")
    @ApiResponse(responseCode = "400", description = "형식이 맞지 않음")
    @ApiResponse(responseCode = "403", description = "OPERATOR 미만")
    @ApiResponse(responseCode = "404", description = "없는 테마")
    @ApiResponse(responseCode = "422", description = "글자 대비가 모자람(code UNREADABLE_THEME)")
    AdminColorThemeResponse edit(
            @Parameter(hidden = true) Jwt admin,
            String id,
            ColorThemeBody request,
            @Parameter(hidden = true) HttpServletRequest httpRequest);
}
