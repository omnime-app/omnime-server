package com.jaeychoi.omnime.domain.admin.ops;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 짝을 맺으려는 관리자 계정이 없다. HTTP 404. */
public class OpsAdminNotFoundException extends DomainException {

    public OpsAdminNotFoundException(UUID adminId) {
        super("Admin not found: " + adminId);
    }
}
