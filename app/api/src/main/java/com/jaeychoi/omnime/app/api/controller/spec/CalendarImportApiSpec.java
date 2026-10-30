package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CalendarImportController.CalendarAccountResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarImportController.ConnectRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "CalendarImport", description = "서버가 외부 캘린더에서 한 방향으로 가져오는 계정 (네이버 예약)")
public interface CalendarImportApiSpec {

    @Operation(
            summary = "가져오기 계정 조회",
            description = "설정 화면이 연결 상태를 그릴 때 부른다. 외부를 부르지 않는다."
                    + " status가 NEEDS_RECONNECT면 네이버가 자격을 거절한 것이라 다시 연결해야 한다."
                    + " lastSyncedAt이 비어 있으면 아직 한 번도 가져오지 못했다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)")
    CalendarAccountResponse get(Jwt accessToken, String providerKey);

    @Operation(
            summary = "가져오기 계정 연결",
            description = "아이디와 애플리케이션 비밀번호로 연결하고 곧바로 한 번 가져온다. 이미 연결돼 있으면 자격을 갈아"
                    + " 끼운다(재연결). 가져온 일정은 readOnly이고 응답의 source는 IMPORTED(저장된 출처는 CALENDAR), sourcePlatform은"
                    + " 제공자 키, sourceChannelName은 캘린더 이름이다 — 둘 다 캘린더 이음에서 읽는다. 첫 가져오기가 네이버에 닿지"
                    + " 못해도 연결은 성공이다.")
    @ApiResponse(responseCode = "200", description = "연결 성공")
    @ApiResponse(responseCode = "400", description = "서버가 가져오지 않는 제공자이거나 본문이 잘못됨")
    @ApiResponse(
            responseCode = "422",
            description = "네이버가 자격을 거절함 (code CALENDAR_CREDENTIALS_REJECTED — 로그인 비밀번호를 넣은 경우가 흔하다)"
                    + " 또는 로그인은 됐지만 예약 캘린더가 없음 (code IMPORT_CALENDAR_NOT_FOUND)")
    @ApiResponse(responseCode = "502", description = "네이버에 닿지 못함 (code CALENDAR_UNAVAILABLE). 저장하지 않았다")
    CalendarAccountResponse connect(Jwt accessToken, String providerKey, ConnectRequest request);

    @Operation(
            summary = "지금 가져오기",
            description = "원본에 바로 맞춘다. 1분 안에 이미 맞췄으면 네이버를 다시 부르지 않고 지금 상태를 돌려준다."
                    + " 자격이 거절되면 오류가 아니라 status NEEDS_RECONNECT로 돌려준다.")
    @ApiResponse(responseCode = "200", description = "맞춘 뒤의 상태")
    @ApiResponse(responseCode = "404", description = "연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)")
    @ApiResponse(responseCode = "502", description = "네이버에 닿지 못함 (code CALENDAR_UNAVAILABLE)")
    CalendarAccountResponse sync(Jwt accessToken, String providerKey);

    @Operation(summary = "가져오기 계정 연결 해제", description = "가져온 일정, 대응표, 저장한 비밀번호를 함께 지운다. 네이버의 예약은 건드리지 않는다.")
    @ApiResponse(responseCode = "204", description = "해제 성공")
    @ApiResponse(responseCode = "404", description = "연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)")
    ResponseEntity<Void> disconnect(Jwt accessToken, String providerKey);
}
