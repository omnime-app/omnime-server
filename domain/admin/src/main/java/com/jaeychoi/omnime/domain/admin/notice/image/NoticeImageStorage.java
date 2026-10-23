package com.jaeychoi.omnime.domain.admin.notice.image;

/** 공지 사진이 놓이는 저장소. 공개 버킷이라 읽기 주소에 만료가 없다. */
public interface NoticeImageStorage {

    /** 이 키에 {@code sizeBytes} 바이트를 올릴 수 있는 주소. 크기가 서명에 들어가서 다른 크기로 올리면 저장소가 거절한다. */
    PresignedNoticeImageUpload presignUpload(String objectKey, String mimeType, long sizeBytes);

    /** 키의 공개 주소. 키 앞부분만 주면 그 아래 주소들의 앞부분이 된다. */
    String publicUrl(String objectKey);

    /** 없는 객체면 성공이다. */
    void delete(String objectKey);
}
