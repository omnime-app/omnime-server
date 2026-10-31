package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.CategoryController.CategoryResponse;
import com.jaeychoi.omnime.app.api.controller.CategoryController.ChangeSharedCategoryRequest;
import com.jaeychoi.omnime.app.api.controller.CategoryController.ChangeTypeRequest;
import com.jaeychoi.omnime.app.api.controller.CategoryController.CreateCategoryRequest;
import com.jaeychoi.omnime.app.api.controller.CategoryController.ReplaceShiftTypesRequest;
import com.jaeychoi.omnime.app.api.controller.CategoryController.SharedCategoryResponse;
import com.jaeychoi.omnime.app.api.controller.CategoryController.ShiftTypeResponse;
import com.jaeychoi.omnime.app.api.controller.CategoryController.TypeChangePreviewResponse;
import com.jaeychoi.omnime.app.api.controller.CategoryController.UpdateCategoryRequest;
import com.jaeychoi.omnime.domain.category.CategoryType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Category", description = "일정 카테고리 조회·생성·수정·삭제")
public interface CategoryApiSpec {

    @Operation(
            summary = "카테고리 목록 조회",
            description =
                    """
                    사용자의 카테고리를 정렬 순서대로 돌려준다. 가입 시 만들어진 6개(성격마다 하나, 근무가 맨 끝)를 포함하며, 그것은 builtIn=true로 표시된다.
                    scheduleCount는 그 카테고리를 쓰는 살아 있는 일정 수다 — 한도에 막혔을 때 무엇을 지울지 정하는 값이라
                    0이면 지워도 잃을 것이 없다는 뜻이다.
                    shiftTypes는 근무 종류(type SHIFT)의 근무 시간대 목록(차례대로)이고 다른 성격은 빈 배열이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<CategoryResponse> list(Jwt accessToken);

    @Operation(
            summary = "근무 시간대 목록",
            description =
                    """
                    근무 종류의 근무 시간대(차례대로). 성격이 근무가 아닌 종류는 빈 배열이다(근무에서 바꾼 종류의 시간대는 숨길 뿐
                    지우지 않아, 다시 근무로 바꾸면 돌아온다). start·end는 "HH:mm"이고 끝이 시작보다 이르면 다음 날 끝난다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "CATEGORY_NOT_FOUND — 내 종류가 아님")
    List<ShiftTypeResponse> shiftTypes(Jwt accessToken, UUID id);

    @Operation(
            summary = "근무 시간대 저장(목록 통째)",
            description =
                    """
                    화면의 목록 그대로 보낸다 — id가 있으면 고치기, 없으면 새로, 빠진 것은 지우기. 한 트랜잭션이고 응답은 저장된
                    목록이다. 종류당 최대 6개. 이름 1~20자·약칭 1~3자(한 종류 안에서 겹치지 않음, 대소문자 무시)·시작≠끝·
                    휴게 < 근무 길이·색 16자 이하. night를 비우면 22시~06시와 3시간 이상 겹칠 때 야간이다.
                    고친 시간대는 앞으로 넣는 근무에만 쓰이고 이미 넣은 근무의 약칭·이름·색·시각은 그대로다. 지운 시간대로 넣은
                    근무는 shift.typeId만 빠지고 약칭·이름·색은 남는다.
                    """)
    @ApiResponse(responseCode = "200", description = "저장된 목록")
    @ApiResponse(
            responseCode = "400",
            description = "CATEGORY_NOT_SHIFT(근무 종류가 아님) · SHIFT_TYPE_LIMIT(7개 이상, details[0].limit=6) ·"
                    + " SHIFT_TYPE_INVALID(details[0].reason: INVALID_NAME·INVALID_CODE·INVALID_TIME·INVALID_BREAK·"
                    + "INVALID_COLOR·DUPLICATE_CODE) · SHIFT_TYPE_NOT_FOUND(이 종류에 없는 id)")
    @ApiResponse(responseCode = "404", description = "CATEGORY_NOT_FOUND — 내 종류가 아님")
    List<ShiftTypeResponse> replaceShiftTypes(Jwt accessToken, UUID id, ReplaceShiftTypesRequest request);

    @Operation(
            summary = "카테고리 생성",
            description =
                    """
                    카테고리를 만든다. 색은 #RRGGBB 헥스다.
                    type은 이 카테고리로 지정한 일정이 앱에서 어떻게 동작하는지를 정한다
                    (PLAIN/TODO/CHALLENGE/ANNIVERSARY/ITINERARY/SHIFT). **보내지 않으면 PLAIN이다.**
                    개수 상한은 요금제가 정하고(GET /v1/me/plan의 limits.maxCategories), 가입 시 만들어진 6개도 센다.
                    """)
    @ApiResponse(responseCode = "201", description = "생성 성공")
    @ApiResponse(responseCode = "400", description = "색이 #RRGGBB 형식이 아님")
    @ApiResponse(responseCode = "409", description = "이름이 이미 있거나 직접 만든 카테고리 수가 요금제 상한에 닿음")
    ResponseEntity<CategoryResponse> create(Jwt accessToken, CreateCategoryRequest request);

    @Operation(
            summary = "공유 종류 조회",
            description =
                    """
                    공유받은 일정이 달력에 보이는 색. 받은 일정의 종류는 소유자만 정하므로 받은 사람에게는 이 색 하나로 보인다.
                    이름("공유")과 성격은 고정이라 싣지 않는다. 바꾼 적이 없으면 #FFB937이다.
                    종류 목록(GET /v1/categories)에는 들지 않고 종류 수 한도에도 세지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    SharedCategoryResponse shared(Jwt accessToken);

    @Operation(summary = "공유 종류 색 바꾸기", description = "색만 바꾼다. #RRGGBB 헥스이고 대문자로 적는다.")
    @ApiResponse(responseCode = "200", description = "바꾼 색")
    @ApiResponse(responseCode = "400", description = "#RRGGBB가 아님")
    SharedCategoryResponse changeShared(Jwt accessToken, ChangeSharedCategoryRequest request);

    @Operation(
            summary = "카테고리 수정",
            description =
                    """
                    이름·색을 바꾼다. 색은 #RRGGBB 헥스다. 보내지 않은 칸은 그대로 둔다.
                    **성격(type)은 실어 보내도 읽지 않는다** — 성격은 PATCH /v1/categories/{id}/type으로만 바뀐다.
                    """)
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(responseCode = "400", description = "색이 #RRGGBB 형식이 아님")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "바꾸려는 이름이 이미 있음")
    CategoryResponse update(Jwt accessToken, UUID id, UpdateCategoryRequest request);

    @Operation(summary = "카테고리 삭제", description = "카테고리를 지운다. 그 카테고리를 쓰던 일정은 무카테고리가 된다.")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    ResponseEntity<Void> delete(Jwt accessToken, UUID id);

    @Operation(
            summary = "성격을 바꾸면 무슨 일이 일어나나",
            description =
                    """
                    **아무것도 바꾸지 않는다.** 확인 창의 재료만 돌려준다.
                    affected는 이 종류로 지정한 일정 수, movesToDescription은 메모로 옮겨 적을 단계 수다
                    (지우는 것이 아니라 옮기는 것이다).
                    needsRecurrence가 참이면 앱이 반복을 먼저 받아야 한다 — 챌린지는 반복이 필수다.
                    loses는 RECURRENCE/STEPS/STREAK/CHECK/COURSE_HIDDEN/SHIFT_HIDDEN 중 해당하는 것들이다.
                    blocked가 참이면 이 바꾸기는 막힌다 — 일정이 든 종류(affected > 0)는 근무(SHIFT)로 바꿀 수 없다
                    (바꾸기는 400 SHIFT_TYPE_CHANGE_HAS_SCHEDULES). 빈 종류는 바꿀 수 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    TypeChangePreviewResponse previewTypeChange(Jwt accessToken, UUID id, CategoryType to);

    @Operation(
            summary = "성격 바꾸기",
            description =
                    """
                    성격을 바꾸고 그 종류의 일정을 한 단위로 정리한다.
                    단계는 메모 맨 아래로 옮겨 적고 표에서 지운다. **완료 기록은 지우지 않는다** — 되돌리면 되살아나야 한다.
                    챌린지로 갈 때 오는 쪽에 반복이 없으면 recurrence를 함께 보내야 하고, 없으면 400이다.
                    일정이 든 종류는 근무(SHIFT)로 바꿀 수 없다(400 SHIFT_TYPE_CHANGE_HAS_SCHEDULES) — 그 일정들에는 근무 시간대가 없다.
                    근무로 옮기려면 일정마다 수정(PATCH /v1/schedules/{id})에서 근무 종류와 shiftTypeId를 함께 보낸다.
                    """)
    @ApiResponse(responseCode = "200", description = "바꾼 카테고리")
    @ApiResponse(
            responseCode = "400",
            description = "챌린지로 바꾸는데 반복을 주지 않음 · SHIFT_TYPE_CHANGE_HAS_SCHEDULES(일정이 든 종류를 근무로 바꾸려 함)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 카테고리이거나 존재하지 않음")
    CategoryResponse changeType(Jwt accessToken, UUID id, ChangeTypeRequest request);
}
