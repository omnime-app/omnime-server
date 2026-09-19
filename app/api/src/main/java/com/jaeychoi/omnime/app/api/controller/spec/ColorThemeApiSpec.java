package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.app.api.controller.ColorThemeController.ThemeCatalogResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Theme", description = "앱에서 고르는 컬러 테마 목록")
@SecurityRequirements // 인증 없이 호출한다
public interface ColorThemeApiSpec {

    @Operation(
            summary = "컬러 테마 목록",
            description = "앱의 기본 테마를 뺀 테마들을 보여 줄 순서대로 돌려준다. 글자 대비 기준을 넘지 못한 테마는 빠진다. "
                    + "색은 모두 #RRGGBB. formatVersion이 앱이 아는 것보다 높으면 앱은 이 목록을 쓰지 않는다.")
    @ApiResponse(responseCode = "200", description = "목록. ETag 헤더에 version이 실린다")
    @ApiResponse(responseCode = "304", description = "If-None-Match의 version과 같아 바뀐 것이 없음")
    ResponseEntity<ThemeCatalogResponse> list(@Parameter(description = "가진 목록의 ETag(따옴표 포함)") String ifNoneMatch);
}
