package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.jaeychoi.omnime.domain.category.shift.InMemoryCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ListCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ReplaceCategoryShiftTypes;

/**
 * 종류 끝점의 계약. 성격은 {@code PATCH /{id}/type}으로만 바뀐다 — 이름·색 고치기에 실려 온 성격은 읽지 않는다(개인 근무 서버
 * 설계 Q3). 근무를 기본으로 읽는 옛 앱이 이름만 고쳐도 {@code "type":"PLAIN"}을 함께 보낸다.
 */
class CategoryControllerTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryCategoryShiftTypes shiftTypes = new InMemoryCategoryShiftTypes();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new CategoryController(
                    new ListCategories(categories, ids -> Map.of()),
                    null,
                    new UpdateCategory(categories),
                    null,
                    null,
                    null,
                    null,
                    new ListCategoryShiftTypes(categories, shiftTypes),
                    new ReplaceCategoryShiftTypes(categories, shiftTypes)))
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

    @Test
    void savesTheShiftTypesAsAWholeListAndListsThemWithTheCategory() throws Exception {
        new SeedDefaultCategories(categories).seed(USER_ID);
        ScheduleCategory shift = shiftCategory();

        mockMvc.perform(
                        put("/v1/categories/{id}/shift-types", shift.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"shiftTypes": [
                                  {"name": "데이", "code": "D", "start": "07:00", "end": "15:00", "breakMinutes": 60, "color": "#2563EB"},
                                  {"name": "나이트", "code": "N", "start": "23:00", "end": "07:00", "breakMinutes": 60}
                                ]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("D"))
                .andExpect(jsonPath("$[0].start").value("07:00"))
                .andExpect(jsonPath("$[0].end").value("15:00"))
                .andExpect(jsonPath("$[0].breakMinutes").value(60))
                .andExpect(jsonPath("$[0].night").value(false))
                .andExpect(jsonPath("$[0].color").value("#2563EB"))
                .andExpect(jsonPath("$[1].night").value(true))
                .andExpect(jsonPath("$[1].id").exists());

        mockMvc.perform(get("/v1/categories"))
                .andExpect(jsonPath("$[5].shiftTypes.length()").value(2))
                .andExpect(jsonPath("$[5].shiftTypes[1].code").value("N"))
                .andExpect(jsonPath("$[0].shiftTypes.length()").value(0));
        mockMvc.perform(get("/v1/categories/{id}/shift-types", shift.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void refusesShiftTypesOutsideTheRules() throws Exception {
        new SeedDefaultCategories(categories).seed(USER_ID);
        ScheduleCategory shift = shiftCategory();
        ScheduleCategory plain = categories.findAllByUserId(USER_ID).getFirst();
        String one = "{\"name\": \"데이\", \"code\": \"%s\", \"start\": \"%s\", \"end\": \"15:00\"}";

        mockMvc.perform(put("/v1/categories/{id}/shift-types", plain.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shiftTypes\": [" + one.formatted("D", "07:00") + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_SHIFT"))
                .andExpect(jsonPath("$.message").value("근무 종류에서만 근무 시간대를 설정할 수 있어요."));
        String seven = String.join(
                ",",
                java.util.stream.IntStream.range(0, 7)
                        .mapToObj(i -> one.formatted("S" + i, "0" + i + ":00"))
                        .toList());
        mockMvc.perform(put("/v1/categories/{id}/shift-types", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shiftTypes\": [" + seven + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_LIMIT"))
                .andExpect(jsonPath("$.details[0].limit").value(6))
                .andExpect(jsonPath("$.message").value("근무 시간대는 최대 6개까지 추가할 수 있어요."));
        mockMvc.perform(put("/v1/categories/{id}/shift-types", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shiftTypes\": [" + one.formatted("D", "15:00") + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_INVALID"))
                .andExpect(jsonPath("$.details[0].reason").value("INVALID_TIME"));
        mockMvc.perform(put("/v1/categories/{id}/shift-types", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shiftTypes\": [" + one.formatted("D", "07:00") + "," + one.formatted("D", "08:00")
                                + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].reason").value("DUPLICATE_CODE"))
                .andExpect(jsonPath("$.message").value("같은 근무 약칭이 이미 있어요."));
        mockMvc.perform(get("/v1/categories/{id}/shift-types", java.util.UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    private ScheduleCategory shiftCategory() {
        return categories.findAllByUserId(USER_ID).stream()
                .filter(category -> category.builtInKey() == BuiltInCategory.SHIFT)
                .findFirst()
                .orElseThrow();
    }
}
