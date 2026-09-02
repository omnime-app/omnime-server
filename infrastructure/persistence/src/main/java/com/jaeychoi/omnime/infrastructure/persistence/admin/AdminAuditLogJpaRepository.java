package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface AdminAuditLogJpaRepository extends JpaRepository<AdminAuditLogEntity, UUID> {}
