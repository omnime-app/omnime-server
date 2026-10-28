package com.jaeychoi.omnime.domain.admin.ops;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 관리자 ↔ 운영 채널 사용자의 짝(ops_operators). 관리자 하나에 짝 하나, 운영 채널 사용자 하나에 관리자 하나다. 버튼 권한은 이 짝과 그때의
 * 관리자 등급·상태로 판단한다({@code JdbcOperators}) — 여기서 맺는 것은 짝뿐이다.
 */
public interface OpsOperatorLinks {

    /** 활성이고 운영 쓰기(OPERATOR·OWNER)를 할 수 있는 관리자 전부와 그 짝. 짝이 없는 관리자도 실린다. */
    List<OpsOperatorLink> list();

    /** 이 관리자의 줄. 활성 OPERATOR·OWNER가 아니면 비어 있다. */
    Optional<OpsOperatorLink> find(UUID adminId);

    /**
     * 이 관리자의 짝을 {@code channelUserRef}로 맺는다. 이미 다른 짝이 있으면 바꾼다. 한 문장이라 둘이 같이 맺어도 한쪽만 된다.
     *
     * @return 그 운영 채널 사용자가 이미 다른 관리자의 짝이면 false(아무것도 바꾸지 않는다)
     */
    boolean link(UUID adminId, String channelUserRef, Instant at);

    /** @return 풀어낸 운영 채널 사용자 id. 짝이 없었으면 비어 있다 */
    Optional<String> unlink(UUID adminId);
}
