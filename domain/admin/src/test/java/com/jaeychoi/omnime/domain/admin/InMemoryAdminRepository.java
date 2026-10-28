package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 관리자 계정을 읽는 유스케이스가 여러 패키지에 있어 공개해 둔다. 시험 전용이다. */
public class InMemoryAdminRepository implements AdminRepository {

    private final Map<UUID, Admin> stored = new LinkedHashMap<>();

    @Override
    public Optional<Admin> findByEmail(String email) {
        return stored.values().stream()
                .filter(admin -> admin.email().equals(email))
                .findFirst();
    }

    @Override
    public Optional<Admin> findById(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Admin save(Admin admin) {
        stored.put(admin.id(), admin);
        return admin;
    }

    @Override
    public void touchSignedInAt(UUID adminId, Instant signedInAt) {
        Admin admin = stored.get(adminId);
        if (admin != null) {
            stored.put(
                    adminId,
                    new Admin(
                            admin.id(),
                            admin.email(),
                            admin.passwordHash(),
                            admin.role(),
                            admin.status(),
                            signedInAt,
                            admin.createdAt()));
        }
    }

    @Override
    public boolean isEmpty() {
        return stored.isEmpty();
    }
}
