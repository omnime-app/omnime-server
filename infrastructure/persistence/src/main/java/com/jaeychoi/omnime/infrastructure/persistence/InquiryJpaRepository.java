package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface InquiryJpaRepository extends JpaRepository<InquiryEntity, UUID> {}
