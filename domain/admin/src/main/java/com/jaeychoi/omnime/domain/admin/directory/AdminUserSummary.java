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
 * <p>{@code lastActiveAt}은 <b>앱이 보낸 계측 이벤트를 서버가 마지막으로 받은 시각</b>이다. 사람이 앱을
 * 쓴 때만 잡히고, 캘린더 동기화나 자동 모드처럼 사용자 없이 일정이 바뀐 것은 잡히지 않는다. 계측이 없는
 * 옛 빌드만 쓰는 사람은 비어 있다.
 *
 * <p>{@code status}·{@code withdrawnAt}·{@code anonymized}는 탈퇴를 말한다. 익명화된 회원(탈퇴 30일 뒤)은 닉네임·이메일이
 * 비어 있고 id만 남는다 — 익명화가 닉네임을 자리표시 글로 바꾸므로 그것을 이름처럼 내보내지 않는다.
 */
public record AdminUserSummary(
        UUID id,
        String nickname,
        String maskedEmail,
        List<String> providers,
        Instant createdAt,
        Instant lastActiveAt,
        long scheduleCount,
        long integrationCount,
        AdminUserStatus status,
        Instant withdrawnAt,
        boolean anonymized) {}
