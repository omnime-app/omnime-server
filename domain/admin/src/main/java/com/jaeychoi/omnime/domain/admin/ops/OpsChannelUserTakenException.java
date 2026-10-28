package com.jaeychoi.omnime.domain.admin.ops;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 그 운영 채널 사용자는 이미 다른 관리자의 짝이다. HTTP 409. 옮기려면 먼저 그 관리자의 짝을 푼다 — 말없이 옮기면 그 사람이 누른 버튼이 다른
 * 관리자 이름으로 남기 시작한다.
 */
public class OpsChannelUserTakenException extends DomainException {

    public OpsChannelUserTakenException() {
        super("The channel user is already linked to another admin");
    }
}
