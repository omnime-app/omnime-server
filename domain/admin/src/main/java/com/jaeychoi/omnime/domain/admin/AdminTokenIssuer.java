package com.jaeychoi.omnime.domain.admin;

public interface AdminTokenIssuer {

    /** 권한을 토큰에 실어야 매 요청마다 계정을 다시 읽지 않는다. 정지된 계정은 만료까지 남는다. */
    AdminAccessToken issue(Admin admin);
}
