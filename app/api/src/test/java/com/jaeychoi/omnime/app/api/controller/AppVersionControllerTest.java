package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.app.api.config.AppVersionProperties;

/** 앱은 켜질 때 이 값을 보고 막을지, 알릴지, 그냥 둘지를 정한다. */
class AppVersionControllerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AppVersionController(
                    new AppVersionProperties(Map.of("ios", new AppVersionProperties.Platform("1.6", "1.7.0")))))
            .build();

    @Test
    void answersTheMinimumAndLatestVersionOfThePlatform() throws Exception {
        mvc.perform(get("/v1/app-versions/ios"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumVersion").value("1.6"))
                .andExpect(jsonPath("$.latestVersion").value("1.7.0"));
    }

    @Test
    void readsThePlatformRegardlessOfCase() throws Exception {
        mvc.perform(get("/v1/app-versions/IOS")).andExpect(status().isOk());
    }

    /** 정책이 없는 플랫폼에 기본값을 지어내지 않는다. 앱은 답을 못 받으면 막지 않는다. */
    @Test
    void answersNotFoundForAPlatformWithoutAPolicy() throws Exception {
        mvc.perform(get("/v1/app-versions/android")).andExpect(status().isNotFound());
    }
}
