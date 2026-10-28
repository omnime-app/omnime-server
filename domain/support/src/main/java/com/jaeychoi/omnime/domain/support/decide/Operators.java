package com.jaeychoi.omnime.domain.support.decide;

import java.util.Optional;

/** 운영 채널의 사용자 → 관리자 계정. 짝이 없으면 비어 있다. 역할 이름이 아니라 짝으로만 믿는다. */
public interface Operators {

    Optional<Operator> findByChannelUser(String channelUserRef);
}
