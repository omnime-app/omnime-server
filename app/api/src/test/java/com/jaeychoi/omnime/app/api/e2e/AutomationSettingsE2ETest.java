package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * <b>자동화 설정이 실제로 저장되는가.</b> 실제 HTTP · 실제 Postgres로 PATCH를 두드리고, 응답이 아니라
 * <b>다시 읽은 값</b>으로 판정한다 — 200을 받았다는 것과 값이 남았다는 것은 다른 이야기다.
 *
 * <p>이 시험이 있는 이유는 사용자가 "설정을 바꿔도 적용이 안 된다"고 말했기 때문이다. 화면이 조용히
 * 되돌아가는 증상은 저장 실패를 삼킬 때 나타나고, 그때 서버가 무엇으로 답했는지는 이 자리에서만
 * 확인할 수 있다.
 *
 * <p>프로파일을 {@code e2ewithdraw}로 켜는 것은 그 프로파일이 탈퇴 전용이라서가 아니라, 워커·발송·
 * 연동 OAuth를 전부 끈 E2E 공통 설정이 거기 있기 때문이다. 같은 애노테이션이라야 스프링 컨텍스트와
 * 컨테이너를 앞선 E2E와 나눠 쓴다 — 다르게 적으면 Postgres와 Redis가 한 벌 더 뜬다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2ewithdraw"})
@Import(WithdrawE2EConfig.class)
class AutomationSettingsE2ETest {

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    /**
     * 연동별로 다르게 두는 것이 서버에서 실제로 되는지. 카탈로그에 있는 제공자 키와 직접 입력 키를
     * 함께 보내고, 응답이 아니라 다시 읽은 값으로 확인한다.
     */
    @Test
    @DisplayName("연동마다 다른 모드를 주면 그대로 저장되고 다시 읽힌다")
    void perSourceOverridesArePersisted() {
        UUID userId = newUser();
        try {
            ResponseEntity<String> saved = patch(
                    userId,
                    """
                    {"defaultMode":"MANUAL",
                     "sourceOverrides":{"SLACK":"AUTOMATIC","DISCORD":"MANUAL","WEBEX":null,
                                        "IMAGE":"MANUAL","TEXT":"MANUAL","SHARE":"MANUAL",
                                        "VOICE":"AUTOMATIC"},
                     "minimumConfidence":0.85}
                    """);

            assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(storedOverrides(userId))
                    .as("연동마다 다른 모드를 두는 것은 서버에서 되는 일이다")
                    .containsEntry("slack", "AUTOMATIC")
                    .containsEntry("discord", "MANUAL")
                    .containsEntry("image", "MANUAL")
                    .containsEntry("text", "MANUAL")
                    .as("공유하기도 출처다. iOS는 이 키를 이미 보내고 있었고 서버만 모르고 있었다")
                    .containsEntry("share", "MANUAL")
                    .as("음성은 받아쓴 글이지만 텍스트와 따로 정하는 출처다")
                    .containsEntry("voice", "AUTOMATIC")
                    .as("null은 재정의 제거다. 행이 남으면 기본 모드를 따르지 않는다")
                    .doesNotContainKey("webex");
        } finally {
            purge(userId);
        }
    }

    /**
     * <b>이것이 사용자가 겪은 증상의 자리다.</b> 카탈로그에 없는 키가 하나라도 섞이면 그 항목만
     * 빠지는 것이 아니라 <b>요청 전체가 거절된다</b>. 함께 보낸 멀쩡한 설정도 저장되지 않는다.
     *
     * <p>거절 자체는 의도다 — 모르는 키를 조용히 저장하면 사용자는 설정을 바꿨다고
     * 믿지만 아무 일도 일어나지 않는다. 이 시험이 지키는 것은 거절의 값이 전부-아니면-전무라는 것이다.
     */
    @Test
    @DisplayName("카탈로그에 없는 출처 키가 하나라도 섞이면 요청 전체가 400이고 아무것도 저장되지 않는다")
    void oneUnknownSourceKeyRejectsTheWholeRequest() {
        UUID userId = newUser();
        try {
            patch(
                    userId,
                    """
                    {"defaultMode":"MANUAL","sourceOverrides":{"SLACK":"MANUAL"}}
                    """);
            Map<String, String> before = storedOverrides(userId);

            ResponseEntity<String> rejected = patch(
                    userId,
                    """
                    {"defaultMode":"AUTOMATIC",
                     "sourceOverrides":{"SLACK":"AUTOMATIC","GMAIL":"AUTOMATIC"}}
                    """);

            assertThat(rejected.getStatusCode())
                    .as("GMAIL은 직접 입력도, 앱 출처도, integration_providers에도 없다")
                    .isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(storedOverrides(userId))
                    .as("함께 보낸 SLACK도 저장되지 않는다 — 부분 저장이 아니라 전부 거절이다")
                    .isEqualTo(before);
            assertThat(defaultMode(userId))
                    .as("defaultMode까지 옛 값 그대로다. 사용자가 보기에는 '설정이 저 혼자 되돌아간' 것이다")
                    .isEqualTo("MANUAL");
        } finally {
            purge(userId);
        }
    }

    /**
     * 반자동은 걷어냈고 옛 값을 받아 주는 길은 두지 않는다. 옛 앱이 보내면 <b>400</b>이어야 한다 — 500이면
     * 앱은 서버 장애로 보고 다시 보내고, 조용히 무시하면 사용자는 설정을 바꿨다고 믿는다. 기본 모드와
     * 재정의 값 어느 자리로 와도 같고, 함께 보낸 것도 저장되지 않는다.
     */
    @Test
    @DisplayName("SEMI_AUTOMATIC을 보내면 어느 자리든 400이고 아무것도 저장되지 않는다")
    void theRemovedSemiAutomaticModeIsABadRequest() {
        UUID userId = newUser();
        try {
            patch(
                    userId,
                    """
                    {"defaultMode":"MANUAL","sourceOverrides":{"SLACK":"MANUAL"}}
                    """);

            ResponseEntity<String> asDefault =
                    patch(userId, """
                    {"defaultMode":"SEMI_AUTOMATIC"}
                    """);
            ResponseEntity<String> asOverride = patch(
                    userId,
                    """
                    {"defaultMode":"AUTOMATIC","sourceOverrides":{"SLACK":"SEMI_AUTOMATIC"}}
                    """);
            ResponseEntity<String> asConnectionOverride = patch(
                    userId,
                    """
                    {"connectionOverrides":{"%s":"SEMI_AUTOMATIC"}}
                    """
                            .formatted(UUID.randomUUID()));

            assertThat(asDefault.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(asOverride.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(asConnectionOverride.getStatusCode())
                    .as("본문을 읽는 단계에서 걸리므로 연동 소유 검사(404)보다 먼저다")
                    .isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(defaultMode(userId)).isEqualTo("MANUAL");
            assertThat(storedOverrides(userId)).containsExactly(Map.entry("slack", "MANUAL"));
        } finally {
            purge(userId);
        }
    }

    private ResponseEntity<String> patch(UUID userId, String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(
                "/v1/me/automation-settings", HttpMethod.PATCH, new HttpEntity<>(json, headers), String.class);
    }

    private Map<String, String> storedOverrides(UUID userId) {
        return jdbc.query(
                "SELECT source_kind, mode FROM automation_source_overrides WHERE user_id = ?",
                rs -> {
                    Map<String, String> modes = new java.util.LinkedHashMap<>();
                    while (rs.next()) {
                        modes.put(rs.getString("source_kind"), rs.getString("mode"));
                    }
                    return modes;
                },
                userId);
    }

    private String defaultMode(UUID userId) {
        return jdbc.queryForObject(
                "SELECT default_mode FROM automation_settings WHERE user_id = ?", String.class, userId);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    private void purge(UUID userId) {
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }
}
