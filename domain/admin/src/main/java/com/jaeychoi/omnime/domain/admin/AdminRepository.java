package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AdminRepository {

    /** 이메일은 {@link Admin#normalizeEmail(String)}을 거친 값으로 찾는다. */
    Optional<Admin> findByEmail(String email);

    Optional<Admin> findById(UUID id);

    Admin save(Admin admin);

    void touchSignedInAt(UUID adminId, Instant signedInAt);

    /** 부트스트랩이 "첫 계정인가"를 판단하는 자리. 목록을 세지 않는 이유는 셀 이유가 없어서다. */
    boolean isEmpty();
}
