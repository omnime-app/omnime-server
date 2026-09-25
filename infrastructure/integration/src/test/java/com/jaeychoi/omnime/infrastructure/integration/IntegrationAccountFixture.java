package com.jaeychoi.omnime.infrastructure.integration;

/**
 * 연동을 저장할 때 쓰인 계정 식별자를 제공자 패키지의 테스트가 물어볼 수 있게 한다.
 *
 * <p>수신 어댑터가 만드는 {@code externalAccountId}는 연동을 되찾는 유일한 열쇠이고, 그 값이 연동을
 * 저장할 때 쓴 것과 한 글자라도 다르면 모든 메시지가 조용히 버려진다. 그래서 그 검증은 기대값을 문자열
 * 리터럴로 적어 두면 의미가 없다 — 저장하는 쪽이 바뀌어도 리터럴은 그대로 통과한다.
 *
 * <p>그 값을 만드는 {@code IntegrationAccountResponse}는 제공자 DTO라 이 패키지 밖으로 나가지 않는다.
 * 같은 패키지에 있는 이 픽스처가 결과값만 꺼내 준다.
 */
public final class IntegrationAccountFixture {

    private IntegrationAccountFixture() {}

    /** Slack {@code auth.test} 응답이 만드는 계정 식별자. 워크스페이스와 그 안의 사용자가 함께 붙는다. */
    public static String slackSubject(String teamId, String userId) {
        return new IntegrationAccountResponse(
                        true, null, null, null, null, null, null, null, userId, teamId, null, null, null)
                .subject();
    }
}
