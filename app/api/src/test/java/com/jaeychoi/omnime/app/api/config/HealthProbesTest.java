package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthEndpointGroup;
import org.springframework.boot.actuate.health.HealthEndpointGroups;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 배포가 무중단이 되려면 <b>"지금 요청을 받아도 되는가"</b>를 밖에서 물을 수 있어야 한다. 그 신호가
 * 없으면 로드밸런서는 죽는 중인 앱에도 요청을 계속 보낸다.
 *
 * <p>여기서 잡으려는 것은 설정이 조용히 되돌아가는 일이다. 잘못 되돌아가도 앱은 그대로 뜨고, 증상은
 * 배포하는 날에야 나타난다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthProbesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HealthEndpointGroups groups;

    /**
     * 이것을 부르는 것은 <b>로그인할 수 없는 것들</b>이다 — 컨테이너 런타임과 로드밸런서. 인증을
     * 요구하면 둘 다 401을 받고, 증상은 "앱이 뜨자마자 죽는다"로 나타난다.
     */
    @Test
    void answersTheProbesWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }

    /**
     * <b>공유 의존성을 readiness에 넣지 않는다.</b> DB가 흔들리면 모든 인스턴스가 동시에 빠지는데,
     * 일부가 빠지는 것과 달리 그것은 전면 장애이고 트래픽을 옮길 곳도 없다.
     */
    @Test
    void keepsSharedDependenciesOutOfReadiness() {
        HealthEndpointGroup readiness = group("readiness");

        assertThat(readiness.isMember("readinessState")).isTrue();
        assertThat(readiness.isMember("db")).isFalse();
        assertThat(readiness.isMember("redis")).isFalse();
    }

    /**
     * <b>프로세스 안의 준비는 readiness에 넣는다</b> — 임베딩 모델(embeddingWarmUp)과 근무표 풀이기의 네이티브 라이브러리(solverWarmUp,
     * 근무표 서버 설계 "준비 확인"). 둘 다 실패하면 UP을 내므로 배포를 세우지는 않는다. liveness에는 넣지 않는다 — 준비가 늦다고 다시
     * 띄우면 같은 준비를 처음부터 다시 한다.
     */
    @Test
    void waitsForTheInProcessWarmUpsInReadinessOnly() {
        HealthEndpointGroup readiness = group("readiness");
        HealthEndpointGroup liveness = group("liveness");

        assertThat(readiness.isMember("embeddingWarmUp")).isTrue();
        assertThat(readiness.isMember("solverWarmUp")).isTrue();
        assertThat(liveness.isMember("solverWarmUp")).isFalse();
    }

    /**
     * liveness에 DB를 넣으면 DB가 돌아오지 않은 채로 앱만 재시작을 반복한다 — 재시작이 고치지 못하는
     * 것을 재시작으로 답하는 꼴이다.
     */
    @Test
    void keepsSharedDependenciesOutOfLiveness() {
        HealthEndpointGroup liveness = group("liveness");

        assertThat(liveness.isMember("livenessState")).isTrue();
        assertThat(liveness.isMember("db")).isFalse();
        assertThat(liveness.isMember("redis")).isFalse();
    }

    private HealthEndpointGroup group(String name) {
        HealthEndpointGroup group = groups.get(name);
        assertThat(group).as("health group '%s' is not configured", name).isNotNull();
        return group;
    }
}
