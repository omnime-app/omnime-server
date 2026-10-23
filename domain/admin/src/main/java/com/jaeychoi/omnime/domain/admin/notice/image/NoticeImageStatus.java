package com.jaeychoi.omnime.domain.admin.notice.image;

/** 올리기 주소를 받은 직후는 {@code PENDING}, 다 올렸다는 알림을 받으면 {@code UPLOADED}. 공지에는 {@code UPLOADED}만 묶인다. */
public enum NoticeImageStatus {
    PENDING,
    UPLOADED
}
