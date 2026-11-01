package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.catalog.EventCatalogListing;
import com.jaeychoi.omnime.domain.admin.catalog.EventExploration;
import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEvents;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 이벤트 카탈로그·탐색. 기간·필터 쿼리는 사용 행동과 같다: {@code from}·{@code to}(ISO 시각, 최대 92일, 주지 않으면 최근 24시간),
 * {@code appVersion}, {@code deviceClass}(phone·pad), {@code excludeTestUsers}(기본 true). {@code VIEWER} 이상만 부를 수 있다. 하루는 UTC
 * 날짜다.
 */
@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminEventCatalogApiSpec {

    @Operation(
            summary = "이벤트 카탈로그",
            description =
                    """
                    서버의 analytics/catalog.yml 그대로 — groups(key·name)와 events(name·koreanName·meaning·group·since·
                    properties[name·type·koreanName]), 카탈로그 차례로. 모르는 값은 빈 글이다(group이 비면 묶음 없음). type은
                    string·int·bool. 콘솔의 이벤트·속성 이름표가 여기서 온다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    EventCatalogListing catalog();

    @Operation(
            summary = "이벤트 탐색 › 이벤트 하나",
            description =
                    """
                    카탈로그의 이벤트 name 하나의 users(보낸 사람)·count(건수)·daily(기간의 모든 날, 빈 날은 0). breakdown에
                    속성 이름을 주면 그 속성 값별 users·events(건수 많은 순, 그 속성이 없는 이벤트는 빠짐)를 함께 준다 — 카탈로그에
                    적힌 string·bool 속성만 된다. 주지 않으면 breakdown은 null이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간·필터가 규칙을 벗어났거나 나눌 수 없는 속성(카탈로그에 없음·int)")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 이벤트")
    EventExploration explore(
            String name,
            String breakdown,
            Instant from,
            Instant to,
            String appVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "이벤트 탐색 › 분류 안 된 이벤트",
            description =
                    """
                    기간 안에 들어왔지만 카탈로그에 없는 이벤트의 name·count, 건수 많은 순 최대 200개. 수집은 이것들도 받는다 —
                    카탈로그에 한 줄을 더하면 이벤트 탐색으로 옮겨 간다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    UnclassifiedEvents unclassified(
            Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);
}
