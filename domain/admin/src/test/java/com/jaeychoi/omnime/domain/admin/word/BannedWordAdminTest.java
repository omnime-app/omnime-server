package com.jaeychoi.omnime.domain.admin.word;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 금칙어는 사용자가 쓸 수 있는 말을 바꾼다. 넣고 뺀 것마다 누가 했는지가 남는다. */
class BannedWordAdminTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final String IP = "203.0.113.7";

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC));
    private final List<AdminBannedWord> rows = new ArrayList<>();
    private final BannedWordCatalog catalog = new BannedWordCatalog() {
        @Override
        public PageResult<AdminBannedWord> list(String query, String category, PageRequest page) {
            List<AdminBannedWord> matched = rows.stream()
                    .filter(row -> query == null || row.word().contains(query))
                    .toList();
            return new PageResult<>(matched, page.page(), page.size(), matched.size());
        }

        @Override
        public AddedBannedWords add(List<BannedWordDraft> drafts, UUID adminId) {
            List<AdminBannedWord> added = new ArrayList<>();
            List<String> skipped = new ArrayList<>();
            for (BannedWordDraft draft : drafts) {
                String word = draft.word().replace(" ", "").toLowerCase(Locale.ROOT);
                if (rows.stream().anyMatch(row -> row.word().equals(word))) {
                    skipped.add(word);
                    continue;
                }
                AdminBannedWord row = new AdminBannedWord(UUID.randomUUID(), word, "OTHER", adminId, NOW);
                rows.add(row);
                added.add(row);
            }
            return new AddedBannedWords(added, skipped);
        }

        @Override
        public boolean remove(UUID id) {
            return rows.removeIf(row -> row.id().equals(id));
        }
    };

    @Test
    void addingRecordsHowManyWereAddedAndSkipped() {
        AddedBannedWords result = new AddBannedWords(catalog, audit)
                .add(ADMIN, List.of(new BannedWordDraft("바카라", "SPAM"), new BannedWordDraft("바 카 라", "SPAM")), IP);

        assertThat(result.added()).extracting(AdminBannedWord::word).containsExactly("바카라");
        assertThat(result.skipped()).containsExactly("바카라");
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.ADD_BANNED_WORDS);
            assertThat(log.adminId()).isEqualTo(ADMIN);
            assertThat(log.detail()).isEqualTo("added=1 skipped=1");
        });
    }

    @Test
    void rejectsEmptyBlankAndOversizedRequestsWithoutAudit() {
        AddBannedWords add = new AddBannedWords(catalog, audit);

        assertThatThrownBy(() -> add.add(ADMIN, List.of(), IP)).isInstanceOf(InvalidBannedWordException.class);
        assertThatThrownBy(() -> add.add(ADMIN, List.of(new BannedWordDraft("  ", null)), IP))
                .isInstanceOf(InvalidBannedWordException.class);
        assertThatThrownBy(() -> add.add(ADMIN, Collections.nCopies(201, new BannedWordDraft("a", null)), IP))
                .isInstanceOf(InvalidBannedWordException.class);
        assertThatThrownBy(() -> add.add(ADMIN, List.of(new BannedWordDraft("가".repeat(51), null)), IP))
                .isInstanceOf(InvalidBannedWordException.class);
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void removingRecordsTheWordAndUnknownIdIsNotFound() {
        AddedBannedWords result =
                new AddBannedWords(catalog, audit).add(ADMIN, List.of(new BannedWordDraft("시발", null)), IP);
        UUID id = result.added().get(0).id();
        RemoveBannedWord remove = new RemoveBannedWord(catalog, audit);

        remove.remove(ADMIN, id, IP);

        assertThat(rows).isEmpty();
        assertThat(logs.appended()).last().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.REMOVE_BANNED_WORD);
            assertThat(log.targetId()).isEqualTo(id);
        });
        assertThatThrownBy(() -> remove.remove(ADMIN, id, IP)).isInstanceOf(BannedWordNotFoundException.class);
    }

    @Test
    void listCapsThePageSize() {
        PageResult<AdminBannedWord> page = new ListBannedWords(catalog).list(" ", null, new AdminPageRequest(0, 500));

        assertThat(page.size()).isEqualTo(AdminPageRequest.MAX_PAGE_SIZE);
    }
}
