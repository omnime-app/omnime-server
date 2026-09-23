package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.appversion.AppVersionPolicy;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyRepository;
import com.jaeychoi.omnime.domain.appversion.GetAppVersionPolicy;

/** 앱은 켜질 때 이 값을 보고 막을지, 알릴지, 그냥 둘지를 정한다. */
class AppVersionControllerTest {

    private final AppVersionPolicyRepository policies = new AppVersionPolicyRepository() {
        @Override
        public Optional<AppVersionPolicy> find(String platform) {
            return "ios".equals(platform)
                    ? Optional.of(new AppVersionPolicy("ios", "1.6", "1.7.0", Instant.EPOCH))
                    : Optional.empty();
        }

        @Override
        public List<AppVersionPolicy> findAll() {
            return List.of();
        }

        @Override
        public boolean update(String platform, String minimumVersion, String latestVersion) {
            return false;
        }
    };

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new AppVersionController(new GetAppVersionPolicy(policies)))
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
