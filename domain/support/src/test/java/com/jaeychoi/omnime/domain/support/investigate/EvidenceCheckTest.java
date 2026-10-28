package com.jaeychoi.omnime.domain.support.investigate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** 추론하지 않는다 — 장부에 있는 근거를 단 줄만 남고, 남은 게 없으면 결론 없음, 안내는 근거가 받칠 때만. */
class EvidenceCheckTest {

    private final EvidenceCheck check = new EvidenceCheck();
    private final List<Evidence> ledger = List.of(
            new Evidence("e1", "logs", Optional.empty(), "09:14 token refresh failed"),
            new Evidence("e2", "connections", Optional.empty(), "calendar status NEEDS_RECONNECT"));

    @Test
    void keepsOnlyLinesCitingTheLedger() {
        Investigation result = check.verify(new SubmittedInvestigation(
                List.of(
                        "[e1] 09:14 토큰 갱신이 실패했다",
                        "[e1,e2] 그 뒤 연결 상태가 다시 연결 필요로 바뀌었다",
                        "구글 서버 장애였을 것이다",
                        "[e9] 지어낸 근거",
                        "[e2]   "),
                List.of("사용자가 권한을 거뒀는지는 기록에 없다"),
                UserGuidance.RECONNECT_CALENDAR,
                List.of("e2"),
                ledger));

        assertThat(result.outcome()).isEqualTo(Investigation.Outcome.CONFIRMED);
        assertThat(result.findings())
                .extracting(Investigation.Finding::statement)
                .containsExactly("09:14 토큰 갱신이 실패했다", "그 뒤 연결 상태가 다시 연결 필요로 바뀌었다");
        assertThat(result.droppedUnsupported()).isEqualTo(3);
        assertThat(result.guidance()).isEqualTo(UserGuidance.RECONNECT_CALENDAR);
    }

    @Test
    void withNothingSupportedItConcludesNothingAndDropsTheGuidance() {
        Investigation result = check.verify(new SubmittedInvestigation(
                List.of("아마 네트워크 문제일 것이다"), List.of("기록이 없다"), UserGuidance.UPDATE_APP, List.of("e1"), ledger));

        assertThat(result.outcome()).isEqualTo(Investigation.Outcome.INCONCLUSIVE);
        assertThat(result.findings()).isEmpty();
        assertThat(result.guidance()).isEqualTo(UserGuidance.NONE);
        assertThat(result.evidence()).hasSize(2);
    }

    @Test
    void dropsGuidanceThatNoKeptFindingSupports() {
        Investigation result = check.verify(new SubmittedInvestigation(
                List.of("[e1] 토큰 갱신이 실패했다"), List.of(), UserGuidance.CHECK_NOTIFICATIONS, List.of("e2"), ledger));

        assertThat(result.guidance()).isEqualTo(UserGuidance.NONE);
    }
}
