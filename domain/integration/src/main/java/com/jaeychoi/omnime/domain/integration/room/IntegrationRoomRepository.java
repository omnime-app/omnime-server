package com.jaeychoi.omnime.domain.integration.room;

import java.util.List;
import java.util.UUID;

/** 사용자가 고른 방. 연동 행에 딸려 있고 연동이 지워지면 함께 사라진다. */
public interface IntegrationRoomRepository {

    List<IntegrationRoom> findAllByConnectionId(UUID connectionId);

    /**
     * 고른 목록을 통째로 갈아 끼운다. 추가·삭제를 따로 받지 않는 이유는 클라이언트가 순서를 틀렸을 때
     * 서버 상태가 사용자가 본 화면과 어긋나기 때문이다. 빈 목록은 "아무것도 고르지 않았다"는 뜻이고
     * 그대로 반영된다.
     */
    void replaceAll(UUID connectionId, List<IntegrationRoom> rooms);
}
