package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 회원 목록의 한 줄.
 *
 * <p>{@code maskedEmail}은 <b>가장 먼저 연결한 신원</b>의 것이다. 한 사용자가 제공자를 여럿 붙일 수
 * 있어 이메일이 여럿일 수 있는데, 목록에서 한 사람을 여러 줄로 그리면 "몇 명인가"를 읽을 수 없게
 * 된다. 순서가 나중에 바뀌지 않는 기준이라야 같은 사람이 조회할 때마다 다른 이메일로 보이지 않는다.
 *
 * <p>{@code lastActiveAt}은 <b>앱을 연 시각이 아니라 무언가를 한 시각</b>이다. 일정을 넣었거나 AI
 * 제안을 처리한 때를 센다 — 앱 열기를 세면 알림을 지우려고 연 것까지 활동으로 잡혀, "조용한 사용자"를
 * 가려내는 축이 무뎌진다. 아무것도 한 적이 없으면 비어 있다.
 */
public record AdminUserSummary(
        UUID id,
        String nickname,
        String maskedEmail,
        List<String> providers,
        Instant createdAt,
        Instant lastActiveAt,
        long scheduleCount,
        long integrationCount) {}
