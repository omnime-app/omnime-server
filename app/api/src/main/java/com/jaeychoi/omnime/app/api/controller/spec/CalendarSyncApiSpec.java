package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncDisconnectRequest;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncDisconnectResponse;
import com.jaeychoi.omnime.app.api.controller.CalendarSyncController.CalendarSyncIdentityResponse;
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
                    + " calendarLabel은 기기 캘린더 이름 'Omnime · <표시>'에 붙는 이 계정의 표시(대문자 16진수 6자리)로,"
                    + " 비밀값에서 만들어 같은 계정이면 늘 같다. 앱은 이 계정의 미러를 그 캘린더에만 쓰고,"
                    + " 이름이 'Omnime · '로 시작하지만 표시가 다른 캘린더는 다른 계정 것으로 보고 읽지 않는다."
                    + " previousLabels는 이 계정이 예전에 쓰던 표시로 지금은 늘 빈 배열이다(계정 합치기 때 채운다) —"
                    + " 앱은 그 캘린더의 미러를 지금 캘린더로 옮긴다."
                    + " 대상은 언제나 토큰의 주체다 — 계정을 가리키는 파라미터가 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공. 없었으면 이번 호출이 만든 것이다")
    CalendarSyncIdentityResponse identity(Jwt accessToken);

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
                    + " 함께하는 사람이 있어도 지우고(그 사람들의 달력에서도 사라진다), 하위 작업·체크 기록·회차 예외도 함께 보이지 않는다."
                    + " 목록의 id 중 이 사용자의 그 제공자 짝이 아닌 것(남의 일정·짝 없는 일정·다른 제공자)은 조용히 건너뛴다."
                    + " 읽기 전용 일정(서버가 가져온 네이버 예약 등)은 지우지 않고 짝만 푼다."
                    + " (2) 남은 짝 일정의 짝을 푼다(externalCalendar* 비움, 가져온 사본 표시도 풀림, version 증가)."
                    + " (3) 그 제공자의 서버 쪽 이음(서버가 읽는 캘린더의 것)을 지운다. (4) 끄기 세대를 1 올린다."
                    + " importedScheduleIds는 끄는 기기가 옛 가져온 사본으로 가려낸 일정 id로, 최대 5000개이고 없으면 빈 배열로 읽는다."
                    + " 응답의 pairedScheduleIds는 끄기 전에 그 제공자와 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것)다 —"
                    + " 외부 캘린더에 남은 표식이 이 계정의 것인지 가르는 데 쓴다. 외부 캘린더 쪽 사본은 기기가 이 호출이 성공한 뒤에 지운다.")
    @ApiResponse(responseCode = "200", description = "끄기 성공")
    @ApiResponse(responseCode = "400", description = "캘린더 제공자가 아니거나, importedScheduleIds가 5000개를 넘거나 id 형식이 잘못됐다")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 providerKey")
    CalendarSyncDisconnectResponse disconnectSync(
            Jwt accessToken, String providerKey, CalendarSyncDisconnectRequest request);
}
