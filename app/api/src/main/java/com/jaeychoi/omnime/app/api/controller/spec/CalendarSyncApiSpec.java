package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncIdentityResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncLinkResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncLinkUpsertRequest;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.SyncedSchedulePairPageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "CalendarSync", description = "외부 캘린더 일정과 우리 일정의 대응표")
public interface CalendarSyncApiSpec {

    @Operation(
            summary = "캘린더 동기화 식별자",
            description = "기기 캘린더에 남긴 미러가 이 계정의 것임을 표시할 때 쓰는 계정별 비밀값."
                    + " 앱은 미러의 표시를 이 값으로 서명하고(HMAC-SHA256), 다시 읽을 때 서명이 맞는 것만 자기 것으로 본다."
                    + " 기기 캘린더는 공용 자원이라 한 기기를 여러 계정이 거쳐 갈 수 있고, 서명이 없으면 나중 계정이"
                    + " 앞 계정의 미러를 자기 것으로 읽어 다시 가져오거나 지운다."
                    + " 처음 부르면 만들어 주고 그다음부터는 같은 값이다 — 값이 바뀌면 이미 남긴 미러를 알아보지 못해"
                    + " 같은 일정이 두 벌이 된다. 그래서 기기가 만들지 않고 서버가 갖는다: 새 기기에서도 iCloud에 남아 있는"
                    + " 자기 미러를 알아봐야 한다."
                    + " 대상은 언제나 토큰의 주체다 — 계정을 가리키는 파라미터가 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공. 없었으면 이번 호출이 만든 것이다")
    CalendarSyncIdentityResponse identity(Jwt accessToken);

    @Operation(
            summary = "캘린더 동기화 링크 목록",
            description = "그 제공자의 링크 전부. 앱은 이것을 받아 외부 캘린더와 대조한다."
                    + " remoteVersion은 제공자가 주는 변경 표시를 그대로 담는다 —"
                    + " 애플 로컬 캘린더는 변경 표시가 없어 앱이 뜬 내용 해시가, 구글·CalDAV는 etag가 들어간다."
                    + " connectionId는 비어 있을 수 있고, 그것은 OAuth 연결이 없는 제공자라는 뜻이다(애플 로컬).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아닌 providerKey")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    List<CalendarSyncLinkResponse> links(Jwt accessToken, String providerKey);

    @Operation(
            summary = "캘린더 동기화 링크 묶음 저장",
            description = "(user, providerKey, externalEventId) 기준 upsert다. 앱이 한 번 대조하고 나서 바뀐 링크를 한꺼번에 올린다."
                    + " 부분 갱신이라 받은 목록에 없는 링크는 지우지 않는다 —"
                    + " 대조가 3개월 창 안에서만 일어나므로 없다는 것이 지워졌다는 뜻이 아니다. 지우는 것은 DELETE가 받는다."
                    + " 응답은 그 제공자의 전체 링크다. 방금 올린 것의 id를 앱이 알아야 나중에 지울 대상을 가리킬 수 있다."
                    + " lastSyncedAt은 서버가 찍으므로 요청에 담지 않는다.")
    @ApiResponse(responseCode = "200", description = "저장 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아니거나, 한 번에 보낼 수 있는 수(500)를 넘었다")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    List<CalendarSyncLinkResponse> upsert(Jwt accessToken, CalendarSyncLinkUpsertRequest request);

    @Operation(
            summary = "캘린더 동기화 링크 묶음 삭제",
            description = "앱이 미러를 지웠을 때 남은 링크를 정리한다. 링크만 지우고 일정은 건드리지 않는다."
                    + " 지울 링크는 올릴 링크와 같은 대조 한 번에서 나오므로 id를 묶음으로 받는다."
                    + " 본문이 아니라 질의 문자열인 것은 DELETE 본문을 중간 경로가 실어 나른다는 보장이 없어서이고,"
                    + " 대신 URL 길이에 걸려 한 번에 100개까지다."
                    + " 남의 링크와 없는 id는 조용히 지나가 두 번 불려도 같은 결과다.")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "400", description = "한 번에 보낼 수 있는 수(100)를 넘었다")
    ResponseEntity<Void> delete(Jwt accessToken, List<UUID> ids);

    @Operation(
            summary = "캘린더 동기화 짝 목록",
            description = "사용자가 소유한 일정 중 그 제공자와 짝지어진 것(externalCalendarProvider = providerKey)을 일정 id 오름차순으로 준다."
                    + " 앱이 동기화를 끄기 전에 무엇을 지우고 무엇의 짝만 풀지 세는 데 쓴다."
                    + " imported는 만들기 요청에 짝이 실려 만들어진 일정(외부 원본을 가져온 사본)이다 —"
                    + " 거짓이어도 그 표시가 생기기 전에 가져온 옛 사본일 수 있다. shared는 함께하는 사람이 한 명 이상 있는지다."
                    + " 함께하는 일정(남이 소유한 것)은 들지 않는다. limit은 기본 500, 최대 1000."
                    + " cursor는 앞 응답의 nextCursor를 그대로 보낸다(불투명 문자열). nextCursor가 null이면 마지막 장이다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아니거나, limit이 1~1000 밖이거나, cursor 형식이 잘못됐다")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    SyncedSchedulePairPageResponse pairs(Jwt accessToken, String providerKey, String cursor, int limit);
}
