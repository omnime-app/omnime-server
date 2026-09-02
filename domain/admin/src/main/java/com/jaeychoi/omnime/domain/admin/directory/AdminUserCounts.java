package com.jaeychoi.omnime.domain.admin.directory;

/**
 * 상세에서 보여 줄 셈들. 목록이 아니라 상세에 두는 이유는 <b>한 사람을 열었을 때만 세면 되기</b>
 * 때문이다 — 목록에서 사람마다 세면 페이지를 넘길 때마다 집계가 그만큼 돈다.
 *
 * <p>{@code jobsLast30d}만 기간이 붙는 이유는 나머지가 누적이면 뜻이 있는 데 반해 해석 요청은
 * 누적으로 보면 오래된 사용자가 무조건 커 보이기 때문이다.
 */
public record AdminUserCounts(long schedules, long pendingProposals, long jobsLast30d, long inquiries) {}
