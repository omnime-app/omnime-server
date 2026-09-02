package com.jaeychoi.omnime.domain.admin;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이메일이 없거나, 비밀번호가 틀렸거나, 계정이 정지됐다. <b>셋을 구분해서 내보내지 않는다</b> —
 * 구분하는 순간 로그인 화면이 관리자 이메일 확인 도구가 된다. 어느 쪽이었는지는 로그에만 남는다.
 */
public class InvalidAdminCredentialsException extends DomainException {

    public InvalidAdminCredentialsException() {
        super("Invalid administrator credentials");
    }
}
