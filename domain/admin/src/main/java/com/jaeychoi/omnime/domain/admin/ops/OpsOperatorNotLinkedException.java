package com.jaeychoi.omnime.domain.admin.ops;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이 관리자에게 운영 채널 짝이 없다(없는 관리자 포함). HTTP 404. */
public class OpsOperatorNotLinkedException extends DomainException {

    public OpsOperatorNotLinkedException(UUID adminId) {
        super("No ops channel link for admin: " + adminId);
    }
}
