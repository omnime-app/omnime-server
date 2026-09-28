package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

class ListMemosTest {

    private static final Instant BASE = Instant.parse("2026-09-01T00:00:00Z");

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final ListMemos listMemos = new ListMemos(memos);
    private final UUID userId = UUID.randomUUID();

    @Test
    void listsTheLatestWrittenFirstWithTheTotalOnlyOnTheFirstPage() {
        List<Memo> written = writeMemos(12);

        CursorPage<Memo> first = listMemos.list(userId, null, null);
        CursorPage<Memo> second = listMemos.list(userId, first.nextCursor(), null);

        assertThat(first.content()).hasSize(ListMemos.DEFAULT_PAGE_SIZE);
        assertThat(first.content().getFirst()).isEqualTo(written.getLast());
        assertThat(first.hasNext()).isTrue();
        assertThat(first.totalElements()).contains(12L);
        assertThat(second.content()).containsExactly(written.get(1), written.get(0));
        assertThat(second.hasNext()).isFalse();
        assertThat(second.nextCursor()).isNull();
        assertThat(second.totalElements()).isEmpty();
    }

    /** 커서는 자리가 아니라 값을 든다. 넘기는 사이에 앞쪽 메모를 고쳐도 뒤 페이지는 겹치거나 빠지지 않는다. */
    @Test
    void keepsTheCursorStableWhenAMemoIsEditedDuringPaging() {
        List<Memo> written = writeMemos(6);
        CursorPage<Memo> first = listMemos.list(userId, null, 3);
        Memo newest = written.getLast();
        memos.update(newest.id(), userId, "고침", BASE.plusSeconds(3600));

        CursorPage<Memo> second = listMemos.list(userId, first.nextCursor(), 3);

        assertThat(second.content()).containsExactly(written.get(2), written.get(1), written.get(0));
    }

    /** 같은 시각에 쓴 메모끼리는 id로 가른다. 경계에서 한 줄도 흘리지 않는다. */
    @Test
    void breaksTiesOnTheSameWrittenTimeById() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(memos.put(Memo.write(userId, "같은 때 " + i, BASE)).id());
        }

        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        do {
            CursorPage<Memo> page = listMemos.list(userId, cursor, 2);
            page.content().forEach(memo -> seen.add(memo.id()));
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(seen).containsExactlyInAnyOrderElementsOf(ids).doesNotHaveDuplicates();
    }

    @Test
    void doesNotShowAnotherUsersMemos() {
        memos.put(Memo.write(UUID.randomUUID(), "남의 메모", BASE));

        CursorPage<Memo> page = listMemos.list(userId, null, null);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).contains(0L);
    }

    @Test
    void refusesAPageSizeOutsideOneToFifty() {
        assertThat(listMemos.list(userId, null, 1).content()).isEmpty();
        assertThat(listMemos.list(userId, null, 50).content()).isEmpty();
        assertThatThrownBy(() -> listMemos.list(userId, null, 0))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
        assertThatThrownBy(() -> listMemos.list(userId, null, 51))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);
    }

    @Test
    void refusesACursorItDidNotHandOut() {
        assertThatThrownBy(() -> listMemos.list(userId, "not-a-cursor", null))
                .isInstanceOf(InvalidMemoCursorException.class);
    }

    private List<Memo> writeMemos(int count) {
        List<Memo> written = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            written.add(memos.put(Memo.write(userId, "메모 " + i, BASE.plusSeconds(i))));
        }
        return written;
    }
}
