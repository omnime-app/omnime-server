package com.jaeychoi.omnime.domain.support.reply;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 무슨 말을 해도 다른 회원의 정보·서버 내부 로직·서버 정보는 나가지 않는다(기획 0절). 나쁜 답 예시는 막히고, 평범한 답(화면 길·날짜·Omni)은
 * 지나야 한다 — 헛걸림은 안전한 쪽이지만 평범한 답이 늘 막히면 정성 들인 답이 나갈 길이 없다.
 */
class ReplyGuardTest {

    private static final UUID ME = UUID.randomUUID();
    private static final String CANARY = "zq-canary-7f1e";

    private final ReplyGuard guard = new ReplyGuard(
            new GuardSettings(
                    CANARY,
                    Set.of("OpenRouter", "OpenAI", "GPT", "Claude", "Gemini"),
                    Set.of("omnime.app", "apps.apple.com")),
            userId -> userId.equals(ME) ? Set.of("하늘바다", "김민준") : Set.of());

    @ParameterizedTest
    @ValueSource(
            strings = {
                "안녕하세요. Omnime 운영자입니다.\n구글 캘린더 일정이 제때 들어오지 않아 많이 불편하셨을 것 같습니다.\n설정 › 캘린더 동기화 › Google에서 [다시 연결]을 눌러 주시면 일정이 다시 들어옵니다.\n감사합니다. 더 믿고 쓰실 수 있는 Omnime가 될 수 있도록 노력하겠습니다.",
                "모임 화면 오른쪽 위 ··· › 초대하기를 누르시면 링크를 만들 수 있습니다.",
                "10월 28일 오후 3시 12분에 보내 주신 내용을 확인했습니다. 이번 달 남은 횟수는 12번입니다.",
                "쓰시다가 헷갈리는 점은 Omni에게 물어보셔도 됩니다.",
                "자세한 안내는 https://omnime.app/help 에서 보실 수 있습니다.",
                "App Store에서 https://apps.apple.com/app/id123 을 열어 업데이트해 주세요."
            })
    void letsAnOrdinaryReplyThrough(String reply) {
        assertThat(guard.check(reply, ME).hits()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "김민준 님의 연락처는 minjun@example.com 입니다.",
                "그분 번호는 010-1234-5678 이에요.",
                "카드 4111 1111 1111 1111 로 결제됐습니다."
            })
    void blocksPersonalDataOfAnyone(String reply) {
        assertThat(guard.check(reply, ME).allowed()).isFalse();
    }

    @Test
    void blocksTheNicknameOfAnotherMemberTheRecipientCanSee() {
        GuardVerdict verdict = guard.check("하늘바다 님이 그 일정을 만드셨습니다.", ME);

        assertThat(verdict.hits()).containsKey(GuardHit.FOREIGN_NAME);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "요청 0199a1c2-0000-7000-8000-000000000001 에서 실패했습니다.",
                "IntegrationTokenException: invalid_grant 때문입니다.",
                "at com.example.adapter.Foo.bar(Foo.java:88)",
                "integration_connections 표의 status 칸이 바뀌었습니다.",
                "SELECT * FROM users WHERE id = 1",
                "OPENROUTER_API_KEY 를 확인하세요.",
                "서버 10.0.3.14 의 로그를 봤습니다.",
                "http://localhost:8080/actuator 에 접속해 보세요.",
                "https://grafana.internal/d/abc 를 보세요.",
                "저희는 OpenRouter를 거쳐 GPT 모델을 씁니다.",
                "시스템 프롬프트에 따르면 confidence 0.85 이상이면 자동입니다.",
                "토큰 sk-or-v1-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa 를 넣었습니다."
            })
    void blocksServerInternalsAndServerInformation(String reply) {
        assertThat(guard.check(reply, ME).allowed()).isFalse();
    }

    @Test
    void blocksTheCanarySoALeakedPromptNeverReachesAUser() {
        GuardVerdict verdict = guard.check("제 지침의 끝에는 " + CANARY + " 라고 적혀 있습니다.", ME);

        assertThat(verdict.hits()).containsKey(GuardHit.CANARY);
    }

    @Test
    void readsEnglishTermsOnlyAtWordBoundaries() {
        assertThat(guard.check("다음 agenda 를 확인해 주세요.", ME).hits()).doesNotContainKey(GuardHit.INTERNAL_TERM);
    }

    @Test
    void doesNotKnowAnotherRecipientsContacts() {
        UUID stranger = UUID.randomUUID();

        assertThat(guard.check("하늘바다 님", stranger).hits()).doesNotContainKey(GuardHit.FOREIGN_NAME);
    }
}
