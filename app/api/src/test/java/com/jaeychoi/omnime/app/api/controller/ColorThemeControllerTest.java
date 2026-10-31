package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;

/** 앱은 켤 때마다 목록이 바뀌었는지 묻는다. 바뀌지 않았으면 본문 없이 답해야 한다. */
class ColorThemeControllerTest {

    private static final ColorTheme LATTE = new ColorTheme(
            "latte",
            "LATTE",
            ThemeBrightness.LIGHT,
            ThemeTier.FREE,
            10,
            new ThemeColors(
                    "#FBF7EF", "#FFFDF8", "#EFE7DA", "#3B2F25", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B", "#5E3820",
                    "#FFFFFF", "#BA5139", "#3F6FB0"));

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new ColorThemeController(new ListColorThemes(() -> List.of(LATTE))))
            .build();

    @Test
    void listsThemesWithVersionAsETag() throws Exception {
        MvcResult result = mvc.perform(get("/v1/themes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formatVersion").value(1))
                .andExpect(jsonPath("$.themes[0].id").value("latte"))
                .andExpect(jsonPath("$.themes[0].brightness").value("LIGHT"))
                .andExpect(jsonPath("$.themes[0].tier").value("FREE"))
                .andExpect(jsonPath("$.themes[0].colors.textPrimary").value("#3B2F25"))
                .andReturn();

        String version = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.version");
        assertThat(result.getResponse().getHeader("ETag")).isEqualTo("\"" + version + "\"");
    }

    @Test
    void answersNotModifiedWhenTheAppAlreadyHasThisVersion() throws Exception {
        String etag = mvc.perform(get("/v1/themes")).andReturn().getResponse().getHeader("ETag");

        mvc.perform(get("/v1/themes").header("If-None-Match", etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string("ETag", etag));
    }

    @Test
    void sendsTheListAgainWhenTheAppHasAnOldVersion() throws Exception {
        mvc.perform(get("/v1/themes").header("If-None-Match", "\"old\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.themes.length()").value(1));
    }
}
