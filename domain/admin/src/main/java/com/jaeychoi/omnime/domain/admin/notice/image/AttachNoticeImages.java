package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

/**
 * 공지를 저장할 때 본문 속 사진을 그 공지에 묶는다. 검사({@link #verify})는 저장 전에, 묶기({@link #attach})는 저장과 같은
 * 트랜잭션 안에서 한다.
 *
 * <p>본문이 기준이다. 본문에서 빠진 사진은 묶음이 풀리고 하루 뒤 정리 작업이 지운다 — 곧바로 지우지 않는 것은 저장이 되돌려졌을 때
 * 사진만 사라지지 않게 하려는 것이다.
 */
@RequiredArgsConstructor
public class AttachNoticeImages {

    public static final int MAX_IMAGES_PER_NOTICE = 40;

    private final NoticeImageRepository images;
    private final NoticeImageReferences references;
    private final NoticeImageStorage storage;

    /**
     * 본문 속 사진이 모두 이 공지에 쓸 수 있는 것인지 본다.
     *
     * @param noticeId 고치는 공지. 새로 쓰는 것이면 {@code null}
     * @return 묶을 사진 id들
     */
    public List<UUID> verify(String content, UUID noticeId) {
        List<String> urls = references.imageUrlsIn(content);
        if (urls.size() > MAX_IMAGES_PER_NOTICE) {
            throw new NoticeImageLimitExceededException(urls.size(), MAX_IMAGES_PER_NOTICE);
        }
        if (urls.isEmpty()) {
            return List.of();
        }

        String ownPrefix = storage.publicUrl(RequestNoticeImageUpload.OBJECT_KEY_PREFIX);
        Map<String, NoticeImage> known =
                images.findByUrls(urls).stream().collect(Collectors.toMap(NoticeImage::url, Function.identity()));
        for (String url : urls) {
            NoticeImage image = known.get(url);
            if (image == null) {
                // 우리 주소 모양인데 표에 없으면 정리 작업이 이미 지운 것이다. 다른 사이트 사진과 말을 갈라야 운영자가 할 일을 안다.
                if (url.startsWith(ownPrefix)) {
                    throw new NoticeImageUnavailableException(url);
                }
                throw new ForeignNoticeImageException(url);
            }
            if (!image.canBeUsedBy(noticeId)) {
                throw new NoticeImageUnavailableException(url);
            }
        }
        return urls.stream().map(url -> known.get(url).id()).toList();
    }

    public void attach(UUID noticeId, List<UUID> imageIds) {
        images.replaceLinks(noticeId, imageIds);
    }
}
