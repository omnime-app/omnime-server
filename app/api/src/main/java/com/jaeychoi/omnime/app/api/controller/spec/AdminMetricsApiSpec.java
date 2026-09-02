package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetrics;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminMetricsApiSpec {

    @Operation(
            summary = "운영 요약",
            description =
                    """
                    "지금 정상인가"에 답하는 한 묶음. 가입·일정 생성은 직전 같은 길이 구간과 함께 돌려준다.
                    밀린 잡(stuckPending, stuckRunning)은 기간과 무관하게 지금 값이다.
                    from/to를 주지 않으면 최근 24시간이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "from이 to보다 뒤이거나 기간이 92일을 넘음")
    OverviewMetrics overview(Instant from, Instant to);

    @Operation(
            summary = "해석 품질",
            description =
                    """
                    입력 출처별 결과 분포, confidence 히스토그램(0.1 간격 열 칸), 검토 사유,
                    처리 시간 p50/p95, 재시도율, 잘림 비율, 모델·프롬프트 버전별 성적.
                    NO_SCHEDULE은 FAILED와 나눠 센다 — 잡담에 일정이 없는 것은 실패가 아니다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    InterpretationQuality interpretationQuality(Instant from, Instant to);

    @Operation(
            summary = "메시지 선별",
            description =
                    """
                    선별 상태 분포와 relevance_score 히스토그램(0.05 간격, 통과·탈락을 같은 칸에서 함께 센다).
                    wastedRate는 선별을 통과했는데 NO_SCHEDULE로 끝난 비율 — 임계값을 옮길 근거다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    ScreeningMetrics screening(Instant from, Instant to);
}
