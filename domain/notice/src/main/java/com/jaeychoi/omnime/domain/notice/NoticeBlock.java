package com.jaeychoi.omnime.domain.notice;

import java.util.List;

/**
 * 공지 본문을 앱이 그릴 덩어리로 나눈 것. 본문은 마크다운으로 저장되지만, <b>마크다운을 읽는 일은 서버가 한 번만 한다</b> —
 * 기기마다 읽기 도구가 다르면 애매한 글(줄 맨 앞의 {@code 1.}, 한 줄 바꿈)을 서로 다르게 읽는다. 앱·맥·안드로이드는 이 덩어리를
 * 그리기만 한다(2026-10-23 결정).
 *
 * <p>종류는 관리자 에디터가 만들 수 있는 것뿐이다. 그 밖의 문법(표·코드 등)이 본문에 있으면 글자 그대로 문단이 된다.
 */
public sealed interface NoticeBlock {

    /** 소제목. {@code level}은 1(큰 것) 또는 2(작은 것)다. */
    record Heading(int level, List<NoticeSpan> spans) implements NoticeBlock {
        public Heading {
            spans = List.copyOf(spans);
        }
    }

    record Paragraph(List<NoticeSpan> spans) implements NoticeBlock {
        public Paragraph {
            spans = List.copyOf(spans);
        }
    }

    /** 점 목록 또는 번호 목록. 겹친 목록은 펴서 한 단으로 준다. {@code start}는 번호 목록의 첫 번호다. */
    record ItemList(boolean ordered, int start, List<Item> items) implements NoticeBlock {
        public ItemList {
            items = List.copyOf(items);
        }

        public record Item(List<NoticeSpan> spans) {
            public Item {
                spans = List.copyOf(spans);
            }
        }
    }

    /** 사진. 크기를 아는 사진만 덩어리가 된다. {@code alt}는 화면 읽기 기능이 읽는 설명이고 비면 {@code null}이다. */
    record Image(String url, int width, int height, String alt) implements NoticeBlock {}

    record Divider() implements NoticeBlock {}
}
