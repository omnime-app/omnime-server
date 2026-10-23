package com.jaeychoi.omnime.domain.admin.notice.image;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import lombok.RequiredArgsConstructor;

/**
 * 어느 공지에도 묶이지 않은 채 {@code retention}이 지난 사진을 저장소와 함께 지운다 — 올렸지만 저장하지 않은 것, 글에서 뺀 것, 공지가
 * 지워진 것.
 *
 * <p>저장소를 먼저 지우고 행을 지운다. 저장소 삭제가 실패하면 행이 남아 다음 차례에 다시 시도된다. 반대 순서면 실패한 파일을 가리키는
 * 행이 사라져 그 파일은 영영 남는다. 같은 파일을 두 번 지워도 "없는 객체 = 성공"이라 여러 대가 겹쳐 돌아도 된다.
 */
@RequiredArgsConstructor
public class CleanUpNoticeImages {

    /** 한 번에 지우는 수. 밀린 것이 많아도 한 차례가 길어지지 않게. 남은 것은 다음 차례가 한다. */
    static final int BATCH_SIZE = 100;

    private final NoticeImageRepository images;
    private final NoticeImageStorage storage;
    private final Duration retention;
    private final Clock clock;

    /** @return 지운 사진 수 */
    public int run() {
        Instant cutoff = clock.instant().minus(retention);
        int deleted = 0;
        for (NoticeImage image : images.findUnlinkedCreatedBefore(cutoff, BATCH_SIZE)) {
            storage.delete(image.objectKey());
            if (images.deleteIfUnlinked(image.id())) {
                deleted++;
            }
        }
        return deleted;
    }
}
