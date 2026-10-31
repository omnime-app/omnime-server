package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.SeedDefaultCategories;
import com.jaeychoi.omnime.domain.category.UpdateCategory;

/**
 * 종류 끝점의 계약. 성격은 {@code PATCH /{id}/type}으로만 바뀐다 — 이름·색 고치기에 실려 온 성격은 읽지 않는다(개인 근무 서버
 * 설계 Q3). 근무를 기본으로 읽는 옛 앱이 이름만 고쳐도 {@code "type":"PLAIN"}을 함께 보낸다.
 */
class CategoryControllerTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new CategoryController(
                    new ListCategories(categories, ids -> Map.of()),
                    null,
                    new UpdateCategory(categories),
                    null,
                    null,
                    null,
                    null))
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, Instant.parse("2026-10-31T00:00:00Z")))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void listsTheSixSeededCategoriesWithShiftLast() throws Exception {
        new SeedDefaultCategories(categories).seed(USER_ID);

        mockMvc.perform(get("/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[5].name").value("근무"))
                .andExpect(jsonPath("$[5].type").value("SHIFT"))
                .andExpect(jsonPath("$[5].color").value("#637387"))
                .andExpect(jsonPath("$[5].builtIn").value(true))
                .andExpect(jsonPath("$[5].sortOrder").value(5));
    }

    @Test
    void renamingIgnoresTheTypeTheAppSentAlong() throws Exception {
        new SeedDefaultCategories(categories).seed(USER_ID);
        ScheduleCategory shift = shiftCategory();

        mockMvc.perform(patch("/v1/categories/{id}", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"편의점 알바\", \"color\": \"#E64545\", \"type\": \"PLAIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("편의점 알바"))
                .andExpect(jsonPath("$.color").value("#E64545"))
                .andExpect(jsonPath("$.type").value("SHIFT"));

        assertThat(categories
                        .findByIdAndUserId(shift.id(), USER_ID)
                        .orElseThrow()
                        .type())
                .isEqualTo(CategoryType.SHIFT);
    }

    private ScheduleCategory shiftCategory() {
        return categories.findAllByUserId(USER_ID).stream()
                .filter(category -> category.builtInKey() == BuiltInCategory.SHIFT)
                .findFirst()
                .orElseThrow();
    }
}
