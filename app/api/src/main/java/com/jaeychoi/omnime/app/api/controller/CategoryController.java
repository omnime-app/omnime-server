package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.jaeychoi.omnime.app.api.controller.spec.CategoryApiSpec;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryTypeChangeEffects;
import com.jaeychoi.omnime.domain.category.CategoryUpdate;
import com.jaeychoi.omnime.domain.category.CategoryWithUsage;
import com.jaeychoi.omnime.domain.category.ChangeCategoryType;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.NewCategory;
import com.jaeychoi.omnime.domain.category.PreviewCategoryTypeChange;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.SharedCategoryColor;
import com.jaeychoi.omnime.domain.category.UpdateCategory;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.ListCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ReplaceCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ShiftTypeDraft;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/categories")
public class CategoryController implements CategoryApiSpec {

    private final ListCategories listCategories;
    private final CreateCategory createCategory;
    private final UpdateCategory updateCategory;
    private final DeleteCategory deleteCategory;
    private final PreviewCategoryTypeChange previewTypeChange;
    private final ChangeCategoryType changeType;
    private final SharedCategoryColor sharedCategoryColor;
    private final ListCategoryShiftTypes listShiftTypes;
    private final ReplaceCategoryShiftTypes replaceShiftTypes;

    /** 근무 종류에는 근무 시간대를 함께 싣는다 — 종류 편집의 "근무 시간대 D E N ›"와 새 일정 1장이 따로 부르지 않는다. */
    @Override
    @GetMapping
    public List<CategoryResponse> list(@AuthenticationPrincipal Jwt accessToken) {
        List<CategoryWithUsage> listed = listCategories.list(AuthenticatedUserId.of(accessToken));
        Map<UUID, List<CategoryShiftType>> shiftTypes = listShiftTypes.of(
                listed.stream().map(CategoryWithUsage::category).toList());
        return listed.stream()
                .map(entry -> CategoryResponse.from(
                        entry, shiftTypes.getOrDefault(entry.category().id(), List.of())))
                .toList();
    }

    @Override
    @GetMapping("/{id}/shift-types")
    public List<ShiftTypeResponse> shiftTypes(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return ShiftTypeResponse.listOf(listShiftTypes.list(AuthenticatedUserId.of(accessToken), id));
    }

    /**
     * 근무 시간대를 목록 통째로 저장한다 — id가 있으면 고치기, 없으면 새로, 빠진 것은 지우기. 고친 시간대는 앞으로 넣는 근무에만
     * 쓰인다(이미 넣은 근무의 약칭·이름·색은 그대로).
     */
    @Override
    @PutMapping("/{id}/shift-types")
    public List<ShiftTypeResponse> replaceShiftTypes(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ReplaceShiftTypesRequest request) {
        return ShiftTypeResponse.listOf(replaceShiftTypes.replace(
                AuthenticatedUserId.of(accessToken),
                id,
                request.shiftTypes().stream().map(ShiftTypeRequest::toDraft).toList()));
    }

    @Override
    @GetMapping("/shared")
    public SharedCategoryResponse shared(@AuthenticationPrincipal Jwt accessToken) {
        return new SharedCategoryResponse(sharedCategoryColor.colorOf(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @PutMapping("/shared")
    public SharedCategoryResponse changeShared(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeSharedCategoryRequest request) {
        return new SharedCategoryResponse(
                sharedCategoryColor.change(AuthenticatedUserId.of(accessToken), request.color()));
    }

    @Override
    @PostMapping
    public ResponseEntity<CategoryResponse> create(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CreateCategoryRequest request) {
        ScheduleCategory category = createCategory.create(AuthenticatedUserId.of(accessToken), request.toNewCategory());
        return ResponseEntity.status(HttpStatus.CREATED).body(CategoryResponse.from(category));
    }

    @Override
    @PatchMapping("/{id}")
    public CategoryResponse update(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCategoryRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleCategory category = updateCategory.update(userId, id, request.toCategoryUpdate());
        return CategoryResponse.from(category, shiftTypesOf(category));
    }

    /**
     * <b>아무것도 바꾸지 않고</b> 성격을 바꾸면 무슨 일이 일어날지만 돌려준다. 확인 창의 재료다 —
     * "바꿀까요?"만 물으면 무엇을 잃는지 모른 채 누르게 된다.
     */
    @Override
    @GetMapping("/{id}/type-change")
    public TypeChangePreviewResponse previewTypeChange(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @RequestParam CategoryType to) {
        return TypeChangePreviewResponse.from(
                previewTypeChange.preview(AuthenticatedUserId.of(accessToken), id, to), to);
    }

    /**
     * 성격을 바꾸고 그 종류의 일정을 함께 정리한다. 성격만 바꾸고 일정을 두면 화면과 표가 어긋난다.
     *
     * <p>챌린지로 갈 때 오는 쪽에 반복이 없으면 <b>400</b>이다. 기본값을 슬쩍 넣으면 안 된다 —
     * 매일로 넣었는데 주 2회였던 사람은 매일 체크칸을 보게 된다.
     */
    @Override
    @PatchMapping("/{id}/type")
    public CategoryResponse changeType(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeTypeRequest request) {
        ScheduleCategory category =
                changeType.change(AuthenticatedUserId.of(accessToken), id, request.type(), request.recurrence());
        return CategoryResponse.from(category, shiftTypesOf(category));
    }

    private List<CategoryShiftType> shiftTypesOf(ScheduleCategory category) {
        return listShiftTypes.of(List.of(category)).getOrDefault(category.id(), List.of());
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        deleteCategory.delete(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 색 형식({@code #RRGGBB})은 도메인이 검증한다. 여기서 다시 막으면 오류 본문이 두 갈래가 된다.
     *
     * <p>{@code type}이 없으면 기본이다. 성격을 모르는 앱(1.5.x)이 이 칸 없이 보내는데 거절하면 업데이트하지
     * 않은 사람의 종류 만들기가 죽는다.
     */
    public record CreateCategoryRequest(
            @NotBlank @Size(max = 10) String name, @NotBlank String color, CategoryType type) {

        NewCategory toNewCategory() {
            return new NewCategory(name, color, type);
        }
    }

    /**
     * @param recurrence 챌린지로 갈 때만 보낸다({@code DAILY}/{@code WEEKLY}/…). 미리보기가
     *     {@code needsRecurrence}를 참으로 주면 앱이 반복 고르개를 먼저 띄워 받아 온다
     */
    /** @param color {@code #RRGGBB}. 대소문자는 가리지 않고 대문자로 적는다 */
    public record ChangeSharedCategoryRequest(@NotNull String color) {}

    /** "공유" 종류. 이름("공유")·성격은 고정이라 싣지 않는다 — 앱이 정한다. */
    public record SharedCategoryResponse(String color) {}

    public record ChangeTypeRequest(@NotNull CategoryType type, String recurrence) {}

    /**
     * @param affected 이 종류로 지정한 일정 수
     * @param movesToDescription 메모로 옮겨 적을 단계 수. <b>지우는 것이 아니라 옮기는 것이다</b>
     * @param needsRecurrence 참이면 앱이 반복을 먼저 받아야 한다
     * @param loses 무엇을 잃는지 — {@code RECURRENCE}/{@code STEPS}/{@code STREAK}/{@code CHECK}/{@code COURSE_HIDDEN}/
     *     {@code SHIFT_HIDDEN}
     * @param blocked 참이면 이 바꾸기는 막힌다 — 일정이 든 종류를 근무로 바꾸려 함(바꾸기는 400 {@code SHIFT_TYPE_CHANGE_HAS_SCHEDULES})
     */
    public record TypeChangePreviewResponse(
            int affected, int movesToDescription, boolean needsRecurrence, List<String> loses, boolean blocked) {

        static TypeChangePreviewResponse from(CategoryTypeChangeEffects effects, CategoryType to) {
            return new TypeChangePreviewResponse(
                    effects.affected(),
                    effects.movesToDescription(),
                    effects.needsRecurrence(),
                    effects.loses().stream().map(Enum::name).sorted().toList(),
                    effects.blocksChangeTo(to));
        }
    }

    /**
     * 이름·색만 바꾼다. {@code null} 칸은 그대로 둔다는 뜻이다.
     *
     * <p><b>성격 칸은 없다.</b> 앱이 {@code type}을 실어 보내도 읽지 않는다 — 성격은 {@code PATCH /{id}/type}으로만 바뀐다.
     * 모르는 성격(근무)을 기본으로 읽는 옛 앱이 이름만 고쳐도 성격을 함께 보내 근무가 기본이 되던 틈과, 일정 정리 없이 성격이
     * 바뀌던 틈을 함께 닫는다(개인 근무 서버 설계 Q3).
     */
    public record UpdateCategoryRequest(@Size(max = 10) String name, String color) {

        CategoryUpdate toCategoryUpdate() {
            return new CategoryUpdate(name, color);
        }
    }

    /** 근무 시간대 목록 통째. 최대 6개({@code SHIFT_TYPE_LIMIT}은 도메인이 센다 — 여기서 막으면 오류 본문이 두 갈래가 된다). */
    public record ReplaceShiftTypesRequest(@NotNull List<@NotNull @Valid ShiftTypeRequest> shiftTypes) {}

    /**
     * 근무 시간대 한 줄 — 앱 근무 시간대 화면(모임 근무 규칙과 같은 화면)이 보내는 값.
     *
     * @param id 있으면 그 시간대를 고친다. 없으면 새로 만든다
     * @param start 시작("07:00")
     * @param end 끝("15:00"). 시작보다 이르면 다음 날 끝난다
     * @param breakMinutes 휴게(분). 비우면 0
     * @param night 야간 근무. 비우면 시각으로 정한다(22시~06시와 3시간 이상 겹치면 야간)
     * @param color 색(#RRGGBB). 서버는 길이(16자)만 잰다
     */
    public record ShiftTypeRequest(
            UUID id,
            String name,
            String code,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime start,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime end,
            Integer breakMinutes,
            Boolean night,
            String color) {

        ShiftTypeDraft toDraft() {
            return new ShiftTypeDraft(
                    id, name, code, start, end, breakMinutes == null ? 0 : breakMinutes, night, color);
        }
    }

    /**
     * 근무 시간대 하나.
     *
     * @param start 시작 "HH:mm"
     * @param end 끝 "HH:mm". 시작보다 이르면 다음 날 끝난다
     * @param night 야간 근무(보낸 값, 비워 보냈으면 시각으로 정한 값)
     */
    public record ShiftTypeResponse(
            UUID id,
            String name,
            String code,
            @JsonFormat(pattern = "HH:mm") LocalTime start,
            @JsonFormat(pattern = "HH:mm") LocalTime end,
            int breakMinutes,
            boolean night,
            String color) {

        static List<ShiftTypeResponse> listOf(List<CategoryShiftType> types) {
            return types.stream()
                    .map(type -> new ShiftTypeResponse(
                            type.id(),
                            type.name(),
                            type.code(),
                            type.start(),
                            type.end(),
                            type.breakMinutes(),
                            type.night(),
                            type.color()))
                    .toList();
        }
    }

    /**
     * @param builtIn 가입 때 심어 준 여섯인지. 동작은 사용자가 만든 것과 같고, <b>한도를 셀 때만</b> 갈린다 —
     *     앱이 "5개 중 3개"를 세려면 어느 것이 심어 준 것인지 알아야 한다
     */
    public record CategoryResponse(
            UUID id,
            String name,
            String color,
            CategoryType type,
            boolean builtIn,
            int sortOrder,
            long scheduleCount,
            /// 근무 종류(type SHIFT)의 근무 시간대(차례대로). 다른 성격은 빈 배열이다 — 근무에서 다른 성격으로 바꾼 종류도 빈 배열이고,
            /// 다시 근무로 바꾸면 돌아온다.
            List<ShiftTypeResponse> shiftTypes) {

        static CategoryResponse from(ScheduleCategory category) {
            return from(category, 0, List.of());
        }

        static CategoryResponse from(ScheduleCategory category, List<CategoryShiftType> shiftTypes) {
            return from(category, 0, shiftTypes);
        }

        static CategoryResponse from(CategoryWithUsage entry, List<CategoryShiftType> shiftTypes) {
            return from(entry.category(), entry.scheduleCount(), shiftTypes);
        }

        private static CategoryResponse from(
                ScheduleCategory category, long scheduleCount, List<CategoryShiftType> shiftTypes) {
            return new CategoryResponse(
                    category.id(),
                    category.name(),
                    category.color(),
                    category.type(),
                    category.isBuiltIn(),
                    category.sortOrder(),
                    scheduleCount,
                    ShiftTypeResponse.listOf(shiftTypes));
        }
    }
}
