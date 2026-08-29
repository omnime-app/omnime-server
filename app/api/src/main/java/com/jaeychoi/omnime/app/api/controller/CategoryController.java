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

import com.jaeychoi.omnime.domain.category.CategoryUpdate;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.NewCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.UpdateCategory;

@RestController
@RequestMapping("/v1/categories")
public class CategoryController {

    private final ListCategories listCategories;
    private final CreateCategory createCategory;
    private final UpdateCategory updateCategory;
    private final DeleteCategory deleteCategory;

    public CategoryController(
            ListCategories listCategories,
            CreateCategory createCategory,
            UpdateCategory updateCategory,
            DeleteCategory deleteCategory) {
        this.listCategories = listCategories;
        this.createCategory = createCategory;
        this.updateCategory = updateCategory;
        this.deleteCategory = deleteCategory;
    }

    @GetMapping
    public List<CategoryResponse> list(@AuthenticationPrincipal Jwt accessToken) {
        return listCategories.list(userIdOf(accessToken)).stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> create(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CreateCategoryRequest request) {
        ScheduleCategory category = createCategory.create(userIdOf(accessToken), request.toNewCategory());
        return ResponseEntity.status(HttpStatus.CREATED).body(CategoryResponse.from(category));
    }

    @PatchMapping("/{id}")
    public CategoryResponse update(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCategoryRequest request) {
        ScheduleCategory category = updateCategory.update(userIdOf(accessToken), id, request.toCategoryUpdate());
        return CategoryResponse.from(category);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        deleteCategory.delete(userIdOf(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다.
     *
     * <p>{@code aud=access} 검사를 통과했으므로 여기 오는 토큰은 우리가 발급한 액세스 토큰뿐이지만,
     * 형식이 어긋나면 500이 아니라 인증 실패로 다룬다({@code MeController} 참고).
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    public record CreateCategoryRequest(@NotBlank @Size(max = 10) String name, @NotBlank String color) {

        NewCategory toNewCategory() {
            return new NewCategory(name, color);
        }
    }

    public record UpdateCategoryRequest(@Size(max = 10) String name, String color) {

        CategoryUpdate toCategoryUpdate() {
            return new CategoryUpdate(name, color);
        }
    }

    public record CategoryResponse(UUID id, String name, String color, String builtInKey, int sortOrder) {

        static CategoryResponse from(ScheduleCategory category) {
            return new CategoryResponse(
                    category.id(),
                    category.name(),
                    category.color().value(),
                    category.builtInKey() != null ? category.builtInKey().name() : null,
                    category.sortOrder());
        }
    }
}
