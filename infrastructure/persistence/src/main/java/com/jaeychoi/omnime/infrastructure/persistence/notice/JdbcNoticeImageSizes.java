package com.jaeychoi.omnime.infrastructure.persistence.notice;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.notice.NoticeImageSize;
import com.jaeychoi.omnime.domain.notice.NoticeImageSizes;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 공지 사진 표를 사용자 쪽에서 읽는다. 쓰는 것은 콘솔 어댑터의 몫이고 여기는 크기만 본다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcNoticeImageSizes implements NoticeImageSizes {

    private final JdbcTemplate jdbc;

    @Override
    public Map<String, NoticeImageSize> ofNotice(UUID noticeId) {
        Map<String, NoticeImageSize> sizes = new LinkedHashMap<>();
        jdbc.query(
                "SELECT url, width, height FROM notice_images WHERE notice_id = ? AND status = 'UPLOADED'",
                rs -> {
                    sizes.put(rs.getString("url"), new NoticeImageSize(rs.getInt("width"), rs.getInt("height")));
                },
                noticeId);
        return sizes;
    }
}
