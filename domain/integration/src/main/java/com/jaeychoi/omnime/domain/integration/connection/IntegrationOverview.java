package com.jaeychoi.omnime.domain.integration.connection;

import java.util.List;

/**
 * 설정 › 연동 한 화면. 사용량은 내가 모임장인 모임들에 붙인 연동의 합계다("연동 2개 중 N개 사용").
 *
 * @param roomsPerIntegration 연동 하나가 고를 수 있는 방 수(연동한 사람 = 나의 요금제)
 */
public record IntegrationOverview(int used, int limit, int roomsPerIntegration, List<TeamIntegrations> teams) {

    public IntegrationOverview {
        teams = List.copyOf(teams);
    }
}
