package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaAdminRepository implements AdminRepository {

    private final AdminJpaRepository admins;

    @Override
    public Optional<Admin> findByEmail(String email) {
        return email == null ? Optional.empty() : admins.findByEmail(email).map(AdminEntity::toDomain);
    }

    @Override
    public Optional<Admin> findById(UUID id) {
        return admins.findById(id).map(AdminEntity::toDomain);
    }

    @Override
    public Admin save(Admin admin) {
        admins.save(AdminEntity.from(admin));
        return admin;
    }

    @Override
    public void touchSignedInAt(UUID adminId, Instant signedInAt) {
        admins.touchSignedInAt(adminId, signedInAt.atOffset(ZoneOffset.UTC));
    }

    @Override
    public boolean isEmpty() {
        return admins.count() == 0;
    }
}
