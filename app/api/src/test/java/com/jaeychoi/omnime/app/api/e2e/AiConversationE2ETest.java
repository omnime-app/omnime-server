package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * 지금의 AI 대화를 실제 HTTP · 실제 Postgres로 읽는다 — 앱에서 보낸 말은 턴이 되고(앞의 것을 읽는 동안 보낸 말은 기다리는 묶음 한
 * 턴), 공유하기는 턴이 아니다. 워커는 꺼져 있어 모델은 부르지 않는다.
 */
class AiConversationE2ETest extends WithdrawE2ESupport {

    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");

    @Test
    @DisplayName("앱에서 보낸 말은 새 턴부터 나오고, 공유하기도 턴이 되며 출처가 SHARE다")
    void servesTheTurnsSentFromTheAiScreenNewestFirst() {
        UUID userId = newUser();
        try {
            String token = accessTokenFor(userId);
            String first = jobIdOf(send(token, "{\"text\":\"내일 3시 회의\"}"));
            String bundle = jobIdOf(send(token, "{\"text\":\"장소는 강남\"}"));
            send(token, "{\"text\":\"민지도 와\"}");
            String share = jobIdOf(send(token, "{\"text\":\"공유한 글\",\"source\":\"share\"}"));

            ResponseEntity<String> page = get("/v1/ai-conversation", bearer(token));

            assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
            String body = page.getBody();
            // 공유는 대화의 턴이지만(2026-10-28 Q3) 대화의 묶음에는 들지 않아 앞의 말을 기다리지 않는다.
            assertThat(body.indexOf(share)).as(body).isGreaterThanOrEqualTo(0).isLessThan(body.indexOf(bundle));
            assertThat(body).contains("\"kind\":\"SHARE\"").contains("\"kind\":\"APP\"");
            assertThat(body.indexOf(bundle)).as(body).isGreaterThanOrEqualTo(0).isLessThan(body.indexOf(first));
            assertThat(body)
                    .contains("\"status\":\"WAITING\"")
                    .contains("\"status\":\"PENDING\"")
                    .contains("\"text\":\"장소는 강남\"")
                    .contains("\"text\":\"민지도 와\"")
                    .contains("\"hasNext\":false");
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("우리가 만든 형식이 아닌 커서는 400이다")
    void refusesACursorItDidNotMake() {
        UUID userId = newUser();
        try {
            ResponseEntity<String> page =
                    get("/v1/ai-conversation?cursor=not-a-cursor", bearer(accessTokenFor(userId)));

            assertThat(page.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        } finally {
            purge(userId);
        }
    }

    private ResponseEntity<String> send(String token, String body) {
        ResponseEntity<String> response = post("/v1/schedule-interpretations", bearer(token), body);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        return response;
    }

    private static String jobIdOf(ResponseEntity<String> response) {
        Matcher matcher = JOB_ID.matcher(response.getBody());
        assertThat(matcher.find()).as(response.getBody()).isTrue();
        return matcher.group(1);
    }
}
