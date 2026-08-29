package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CategoryController.CategoryResponse;
import com.jaeychoi.omnime.app.api.controller.CategoryController.CreateCategoryRequest;
import com.jaeychoi.omnime.app.api.controller.CategoryController.UpdateCategoryRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Category", description = "일정 카테고리 조회·생성·수정·삭제")
public interface CategoryApiSpec {

    @Operation(summary = "카테고리 목록 조회", description = "사용자의 카테고리를 정렬 순서대로 돌려준다. 가입 시 만들어진 4개를 포함한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<CategoryResponse> list(Jwt accessToken);

    @Operation(
            summary = "카테고리 생성",
            description = "카테고리를 만든다. 색은 #RRGGBB 헥스다. 이름 중복이거나 최대 개수(가입 시 만들어진 4개 포함 20개)를 넘으면 거부한다.")
    @ApiResponse(responseCode = "201", description = "생성 성공")
    @ApiResponse(responseCode = "400", description = "색이 #RRGGBB 형식이 아님")
    @ApiResponse(responseCode = "409", description = "이름이 이미 있거나 카테고리 개수 상한을 초과함")
    ResponseEntity<CategoryResponse> create(Jwt accessToken, CreateCategoryRequest request);

    @Operation(summary = "카테고리 수정", description = "이름·색을 바꾼다. 색은 #RRGGBB 헥스다.")
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(responseCode = "400", description = "색이 #RRGGBB 형식이 아님")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "바꾸려는 이름이 이미 있음")
    CategoryResponse update(Jwt accessToken, UUID id, UpdateCategoryRequest request);

    @Operation(summary = "카테고리 삭제", description = "카테고리를 지운다. 그 카테고리를 쓰던 일정은 무카테고리가 된다.")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    ResponseEntity<Void> delete(Jwt accessToken, UUID id);
}
