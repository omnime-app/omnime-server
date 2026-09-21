package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.CategoryApiSpec;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryUpdate;
import com.jaeychoi.omnime.domain.category.CategoryWithUsage;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.NewCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.UpdateCategory;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/categories")
public class CategoryController implements CategoryApiSpec {

    private final ListCategories listCategories;
    private final CreateCategory createCategory;
    private final UpdateCategory updateCategory;
    private final DeleteCategory deleteCategory;

    @Override
    @GetMapping
    public List<CategoryResponse> list(@AuthenticationPrincipal Jwt accessToken) {
        return listCategories.list(AuthenticatedUserId.of(accessToken)).stream()
                .map(CategoryResponse::from)
                .toList();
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
        ScheduleCategory category =
                updateCategory.update(AuthenticatedUserId.of(accessToken), id, request.toCategoryUpdate());
        return CategoryResponse.from(category);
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

    /** {@code null} 칸은 그대로 둔다는 뜻이다 — 성격도 같다. */
    public record UpdateCategoryRequest(@Size(max = 10) String name, String color, CategoryType type) {

        CategoryUpdate toCategoryUpdate() {
            return new CategoryUpdate(name, color, type);
        }
    }

    /**
     * @param builtIn 가입 때 심어 준 넷인지. 동작은 사용자가 만든 것과 같고, <b>한도를 셀 때만</b> 갈린다 —
     *     앱이 "5개 중 3개"를 세려면 어느 것이 심어 준 것인지 알아야 한다
     */
    public record CategoryResponse(
            UUID id, String name, String color, CategoryType type, boolean builtIn, int sortOrder, long scheduleCount) {

        static CategoryResponse from(ScheduleCategory category) {
            return from(category, 0);
        }

        static CategoryResponse from(CategoryWithUsage entry) {
            return from(entry.category(), entry.scheduleCount());
        }

        private static CategoryResponse from(ScheduleCategory category, long scheduleCount) {
            return new CategoryResponse(
                    category.id(),
                    category.name(),
                    category.color(),
                    category.type(),
                    category.isBuiltIn(),
                    category.sortOrder(),
                    scheduleCount);
        }
    }
}
