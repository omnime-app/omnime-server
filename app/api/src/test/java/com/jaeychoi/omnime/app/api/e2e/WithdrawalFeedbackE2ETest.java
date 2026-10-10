package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 탈퇴 사유를 <b>실제 HTTP · 실제 Postgres</b>로 앱의 탈퇴에서 운영 콘솔까지 잇는다. 목록과 회원 상세에는 사용자가 쓴 글이 실리지
 * 않고, 글은 상세 하나에서만 나오며 그때 감사 로그가 남는지를 본다.
 *
 * <p>탈퇴 E2E의 컨텍스트를 함께 쓴다. 시험 클래스마다 컨텍스트를 새로 띄우면 시험 JVM의 힙이 모자란다.
 */
class WithdrawalFeedbackE2ETest extends WithdrawE2ESupport {

    private static final String TEXT = "알림이 너무 많아요";

    @Autowired
    private AdminTokenIssuer adminTokens;

    private final ObjectMapper json = new ObjectMapper();

    private UUID viewerId;
    private String viewer;

    @BeforeEach
    void setUp() {
        String email = "viewer-" + UUID.randomUUID() + "@omnime.test";
        viewerId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'VIEWER', 'ACTIVE')",
                viewerId,
                email);
        viewer = adminTokens
                .issue(new Admin(viewerId, email, "x", AdminRole.VIEWER, AdminStatus.ACTIVE, null, Instant.now()))
                .value();
    }

    @Test
    void aWithdrawalWithoutABodyStillWorksAndLeavesNoRow() {
        UUID userId = newUser();

        assertThat(withdraw(userId, null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM withdrawal_feedback WHERE user_id = ?", Long.class, userId))
                .isZero();
    }

    @Test
    void theListAndTheUserDetailNeverCarryTheTextButTheSingleReadDoesAndIsAudited() throws Exception {
        UUID userId = newUser();
        assertThat(withdraw(userId, "{\"reason\":\"OTHER\",\"detail\":\"  " + TEXT + " \"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        Instant now = Instant.now();
        String range = "?from=" + now.minus(1, ChronoUnit.HOURS) + "&to=" + now.plus(1, ChronoUnit.HOURS);

        ResponseEntity<String> listed = adminGet("/admin/v1/withdrawal-feedback" + range);

        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody()).doesNotContain(TEXT);
        JsonNode page = json.readTree(listed.getBody());
        List<String> reasons = new ArrayList<>();
        long sum = 0;
        for (JsonNode count : page.get("counts")) {
            reasons.add(count.get("reason").asText());
            sum += count.get("count").asLong();
        }
        assertThat(reasons).containsExactly("NOT_USING", "INCONVENIENT", "MISSING_FEATURE", "SWITCHING_APP", "OTHER");
        assertThat(page.get("total").asLong()).isEqualTo(sum).isPositive();
        JsonNode mine = null;
        for (JsonNode item : page.get("items")) {
            if (userId.toString().equals(item.path("userId").asText())) {
                mine = item;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("hasDetail").asBoolean()).isTrue();
        assertThat(mine.has("detail")).isFalse();
        assertThat(auditActions()).as("목록은 글을 싣지 않으므로 남기지 않는다").isEmpty();

        ResponseEntity<String> userDetail = adminGet("/admin/v1/users/" + userId);
        assertThat(userDetail.getBody()).doesNotContain(TEXT);
        JsonNode latest = json.readTree(userDetail.getBody()).get("withdrawalFeedback");
        assertThat(latest.get("id").asText()).isEqualTo(mine.get("id").asText());
        assertThat(latest.get("reason").asText()).isEqualTo("OTHER");
        assertThat(latest.get("hasDetail").asBoolean()).isTrue();
        assertThat(latest.has("detail")).isFalse();

        ResponseEntity<String> opened =
                adminGet("/admin/v1/withdrawal-feedback/" + mine.get("id").asText());
        assertThat(opened.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(opened.getBody()).get("detail").asText()).isEqualTo(TEXT);
        assertThat(auditActions()).containsExactly("VIEW_USER", "VIEW_WITHDRAWAL_FEEDBACK");
    }

    @Test
    void anUnknownRowIsNotFoundAndNotAudited() {
        assertThat(adminGet("/admin/v1/withdrawal-feedback/" + UUID.randomUUID())
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(auditActions()).isEmpty();
    }

    private ResponseEntity<String> withdraw(UUID userId, String body) {
        HttpHeaders headers = bearer(tokenIssuer.issueAccessToken(userId).value());
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return http.exchange("/v1/me", HttpMethod.DELETE, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> adminGet(String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(viewer)), String.class);
    }

    private List<String> auditActions() {
        return jdbc.queryForList(
                "SELECT action FROM admin_audit_logs WHERE admin_id = ? ORDER BY created_at", String.class, viewerId);
    }
}
