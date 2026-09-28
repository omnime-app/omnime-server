package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.SentMessage;

/**
 * 방 묶음 앞의 말(PREVIOUS) — 묶음을 나눠 줄 때 가명을 붙여 묶음 id로 잠깐 남겨 둔 것. 해석은 이것을 문맥으로만 읽는다.
 *
 * <p>남긴 쪽은 연동 도메인(방 묶음 통)이라 여기에는 포트만 둔다. DB에 없고 하루만 남으므로, 사라졌으면 빈 목록이다 — 그때는 문맥
 * 없이 읽는다.
 */
public interface RoomContextLookup {

    /** 묶음 앞의 말. 올라온 차례이고, 말마다 가명과 방에 올라온 때를 든다. */
    List<SentMessage> previousOf(UUID bundleId);
}
