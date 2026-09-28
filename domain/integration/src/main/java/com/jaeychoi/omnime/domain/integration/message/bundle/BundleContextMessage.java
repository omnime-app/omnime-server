package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Instant;

/**
 * 묶음 앞에 문맥으로 붙는 말 하나 — 가명, 글, 방에 올라온 시각. AI에게는 "여기서는 제안을 만들지 말고 문맥으로만 읽어라"는
 * 칸(PREVIOUS)으로 넘어간다. 이미 앞 묶음에서 읽은 말이 다시 제안이 되지 않게 하려는 것이다.
 *
 * <p><b>DB에 남지 않는다.</b> 관문에서 떨어진 말이 섞여 있기 때문이다 — 묶음을 나눠 줄 때 저장소({@code RoomBundleBin})에
 * 묶음 id로 하루만 둔다. 해석이 그 안에 돈다(잡의 시간 예산이 5분이다). 사라진 뒤에 다시 보낸 요청은 문맥 없이 읽힌다.
 */
public record BundleContextMessage(String speaker, String text, Instant occurredAt) {}
