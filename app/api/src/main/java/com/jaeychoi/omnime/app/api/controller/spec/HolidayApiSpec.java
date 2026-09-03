package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.app.api.controller.HolidayController.HolidaysResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Holiday", description = "공휴일 조회")
public interface HolidayApiSpec {

    @Operation(
            summary = "한 해의 공휴일 조회",
            description =
                    """
                    그 해의 공휴일을 통째로 돌려준다. 사용자가 고칠 수 없는 불변 데이터라 조회만 있다.

                    `coverage`가 이 답을 어디까지 믿을 수 있는지 말한다.
                    - `CONFIRMED` — 출처가 그 해를 확인했다. 음력·대체·임시공휴일·선거일이 모두 들어 있다.
                    - `PARTIAL` — 양력 고정까지만 안다. 설날과 추석이 빠져 있으므로 그대로 그리면 안 된다.
                    - `UNKNOWN` — 그 해를 모른다. 목록은 비어 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "달력이 다루는 범위(1900~2100) 밖의 연도")
    HolidaysResponse list(int year);
}
