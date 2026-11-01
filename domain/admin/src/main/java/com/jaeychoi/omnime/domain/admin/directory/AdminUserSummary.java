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
 * <p>{@code status}·{@code withdrawnAt}·{@code anonymized}는 탈퇴를 말한다. 익명화된 회원(탈퇴 30일 뒤)의 닉네임은
 * 익명화가 바꿔 둔 자리표시 글 그대로다 — 콘솔이 {@code anonymized}를 보고 "탈퇴한 회원"으로 그린다(콘솔이 닉네임 없음을 아직 그리지 못해
 * 비우지 않는다).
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
