package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;

@Entity
@Table(name = "inquiries")
class InquiryEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InquiryCategory category;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    @Column(name = "contact_email")
    private String contactEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InquiryStatus status;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected InquiryEntity() {}

    private InquiryEntity(
            UUID id,
            UUID userId,
            InquiryCategory category,
            String title,
            String content,
            String contactEmail,
            InquiryStatus status) {
        this.id = id;
        this.userId = userId;
        this.category = category;
        this.title = title;
        this.content = content;
        this.contactEmail = contactEmail;
        this.status = status;
    }

    static InquiryEntity from(Inquiry inquiry) {
        return new InquiryEntity(
                inquiry.id(),
                inquiry.userId(),
                inquiry.category(),
                inquiry.title(),
                inquiry.content(),
                inquiry.contactEmail(),
                inquiry.status());
    }

    Inquiry toDomain() {
        return new Inquiry(id, userId, category, title, content, contactEmail, status);
    }
}
