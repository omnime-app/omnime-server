package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.app.api.controller.HolidayController.HolidaysResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Holiday", description = "공휴일 조회")
public interface HolidayApiSpec {

    @Operation(summary = "한 해의 공휴일 조회", description = "그 해의 공휴일을 통째로 돌려준다. 사용자가 고칠 수 없는 불변 데이터라 조회만 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "달력이 다루는 범위(1900~2100) 밖의 연도")
    HolidaysResponse list(int year);
}
