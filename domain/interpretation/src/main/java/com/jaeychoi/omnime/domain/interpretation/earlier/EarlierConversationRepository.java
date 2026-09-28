package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.List;
import java.util.UUID;

/**
 * 요청(잡)마다 모델에게 보인 앞 턴의 번호 표. 요청 하나에 하나이고, 요청이 지워지면 함께 지워진다.
 *
 * <p>워커가 앞 턴을 그린 뒤 <b>모델을 부르기 전에</b> 남긴다. 끝난 요청을 되짚을 때 "2번"이 무엇이었는지가 남고, 번호를 푸는 일이
 * 모델이 본 표 그대로를 쓴다는 것이 기록으로도 선다.
 */
public interface EarlierConversationRepository {

    /** 이 요청의 번호 표를 남긴다. <b>이미 있으면 갈아 끼운다</b> — 실패해 다시 돈 시도는 다시 그린 표를 쓴다. */
    void save(UUID jobId, List<EarlierItem> items);

    /** 이 요청의 번호 표. 남긴 것이 없으면 빈 목록이다. */
    List<EarlierItem> findByJobId(UUID jobId);
}
