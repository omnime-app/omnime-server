package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationSettingsJpaRepository extends JpaRepository<NotificationSettingsEntity, UUID> {}
