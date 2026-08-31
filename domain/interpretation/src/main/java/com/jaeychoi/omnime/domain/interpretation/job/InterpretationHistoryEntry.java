package com.jaeychoi.omnime.domain.interpretation.job;

/**
 * 기록 한 줄 — AI에 보낸 요청 하나와 그것이 몇 건의 일정을 낳았는지.
 *
 * <p>단위가 제안이 아니라 <b>요청</b>인 이유는, 사용자가 되짚고 싶은 것이 "무엇을 넣었더니 AI가
 * 무엇이라 답했는가"이기 때문이다. 제안을 단위로 하면 일정을 찾지 못한 요청이 기록에서 통째로
 * 사라져, 사용자가 분명히 보낸 것이 아무 자취도 남기지 않는다.
 *
 * <p><b>제안 본문은 들지 않는다.</b> 목록이 보여주는 것은 "일정 몇 건"까지이고, 무엇이 만들어졌는지는
 * 사용자가 그 요청을 열었을 때 따로 가져온다. 목록이 제안을 통째로 나르면 열어 보지도 않을 것을
 * 페이지마다 실어 보내게 된다.
 *
 * <p>{@code scheduleCount}가 0인 것은 일정을 찾지 못했거나({@code NO_SCHEDULE}), 실패했거나
 * ({@code FAILED}), 아직 처리 중인 요청이다.
 *
 * <p>{@code alreadyRetried}는 이 요청이 이미 한 번 다시 보내졌다는 뜻이다. 재시도는 요청당 한 번뿐이라
 * 목록이 버튼을 보일지 정할 때 쓴다.
 */
public record InterpretationHistoryEntry(InterpretationJob request, long scheduleCount, boolean alreadyRetried) {}
