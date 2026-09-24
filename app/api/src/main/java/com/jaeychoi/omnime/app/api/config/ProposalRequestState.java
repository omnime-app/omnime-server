package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

/**
 * 제안 하나 뒤에 있는 요청의 상태. 인박스 카드가 <b>다시 보내기를 그릴지</b> 정하는 값이다.
 *
 * <p>{@code retryable}의 판정은 기록 화면이 쓰는 것과 같아야 한다
 * ({@code InterpretationHistoryResponse.retryableOf}) — 같은 "다시 보내기"가 어디서 눌렀는지에 따라
 * 되고 안 되면, 사용자는 둘 중 어느 화면을 믿어야 할지 알 수 없다. 실제로 그 비대칭이 한 번 있었고
 * {@link com.jaeychoi.omnime.domain.interpretation.job.RetryInterpretationJob}이 그것을 적어 두었다.
 *
 * <p>{@code requestId}가 있는데 {@code retryable}이 거짓인 것은 <b>이미 한 번 다시 보냈다</b>는 뜻이
 * 대부분이다. 그때 앱은 버튼을 지우고 그 사실을 한 줄로 적는다 — 버튼을 남겨 두면 누를 때마다 409가
 * 돌아오고, 사용자에게는 빠져나갈 길이 없는 카드가 된다.
 *
 * <p>{@code acceptsRenames}는 그 요청을 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 안다고 밝혔는지다.
 * 해석이 이미 그 칸을 빼지만, 응답에서 한 번 더 가린다 — 옛 앱이 보낸 요청의 제안에 새 칸이 실려 나가면 옛 앱은 "바뀌는
 * 것 없음" 카드를 그린다.
 */
public record ProposalRequestState(UUID requestId, boolean retryable, boolean acceptsRenames) {}
