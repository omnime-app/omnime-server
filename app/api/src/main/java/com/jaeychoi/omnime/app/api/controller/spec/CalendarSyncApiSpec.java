package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncDisconnectRequest;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncDisconnectResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncIdentityResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncLinkResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncLinkUpsertRequest;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncStateResponse;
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

    @Operation(
            summary = "캘린더 동기화 끄기 세대",
            description = "그 제공자의 동기화를 몇 번 껐는지(generation)와 마지막으로 끈 서버 시각(disconnectedAt)."
                    + " 한 번도 끈 적 없으면 {\"generation\": 0, \"disconnectedAt\": null}이다."
                    + " 기기는 켤 때의 세대를 기억하고, 대조를 시작할 때와 삭제를 외부 캘린더에 전파하기 직전에 이것과 견준다 —"
                    + " 커졌으면 다른 기기가 동기화를 끄고 양쪽을 정리한 것이므로 대조를 멈추고 스스로 동기화를 끈다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아닌 providerKey")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    CalendarSyncStateResponse state(Jwt accessToken, String providerKey);

    @Operation(
            summary = "캘린더 동기화 끄기(옮긴 일정 삭제)",
            description = "동기화를 끄며 서버 쪽을 동기화 전으로 되돌린다. 한 트랜잭션에서 네 가지를 한다."
                    + " (1) 사용자가 소유한 그 제공자 짝 일정 중 가져온 사본(pairs의 imported=true)과 importedScheduleIds에 든 것을 지운다 —"
                    + " 함께하는 사람이 있어도 지우고(그 사람들의 달력에서도 사라진다), 하위 작업·체크 기록·회차 예외도 함께 사라진다."
                    + " 목록의 id 중 이 사용자의 그 제공자 짝이 아닌 것(남의 일정·짝 없는 일정·다른 제공자)은 조용히 건너뛴다."
                    + " 읽기 전용 일정(서버가 가져온 네이버 예약 등)은 지우지 않고 짝만 푼다."
                    + " (2) 남은 짝 일정의 짝을 푼다(externalCalendar* 비움, 가져온 사본 표시도 풀림, version 증가)."
                    + " (3) 그 제공자의 링크(calendar_sync_links)를 지운다. (4) 끄기 세대를 1 올린다."
                    + " importedScheduleIds는 끄는 기기가 옛 가져온 사본으로 가려낸 일정 id로, 최대 5000개이고 없으면 빈 배열로 읽는다."
                    + " 응답의 pairedScheduleIds는 끄기 전에 그 제공자와 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것)다 —"
                    + " 외부 캘린더에 남은 표식이 이 계정의 것인지 가르는 데 쓴다. 외부 캘린더 쪽 사본은 기기가 이 호출이 성공한 뒤에 지운다.")
    @ApiResponse(responseCode = "200", description = "끄기 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아니거나, importedScheduleIds가 5000개를 넘거나 id 형식이 잘못됐다")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    CalendarSyncDisconnectResponse disconnectSync(
            Jwt accessToken, String providerKey, CalendarSyncDisconnectRequest request);
}
