package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.memo.DeleteMemo;
import com.jaeychoi.omnime.domain.memo.EditMemo;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.InMemoryMemoRepository;
import com.jaeychoi.omnime.domain.memo.ListMemos;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoText;
import com.jaeychoi.omnime.domain.memo.WriteMemo;

/**
 * 메모장의 HTTP 계약. 무료(30장·500자)와 Plus(100장·1,500자)의 한도가 402와 그 {@code code}로 갈리고, 남의 메모는 404로
 * 감춰진다. 앱이 이 본문 모양을 그대로 디코딩하므로 필드 이름이 계약이다.
 */
class MemoControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final UUID FREE = UUID.randomUUID();
    private static final UUID PLUS = UUID.randomUUID();
    private static final Map<UUID, Integer> MAX_MEMOS = Map.of(FREE, 30, PLUS, 100);
    private static final Map<UUID, Integer> MAX_LENGTH = Map.of(FREE, 500, PLUS, 1500);

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final MemoText memoText = new MemoText(MAX_LENGTH::get);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final MemoController controller = new MemoController(
            new ListMemos(memos),
            new GetMemo(memos),
            new WriteMemo(memos, memoText, MAX_MEMOS::get, clock),
            new EditMemo(memos, memoText, clock),
            new DeleteMemo(memos));

    @Test
    void writesAMemoAndAnswersWithItsIdTextAndWrittenTime() throws Exception {
        as(FREE).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("  민지랑 저녁 ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.text").value("민지랑 저녁"))
                .andExpect(jsonPath("$.writtenAt").value("2026-09-28T03:00:00Z"));
    }

    @Test
    void refusesABlankMemoWith400() throws Exception {
        as(FREE).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("   ")))
                .andExpect(status().isBadRequest());
        as(FREE).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refusesTextOverThePlanLengthWith402() throws Exception {
        as(FREE).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("가".repeat(501))))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("MEMO_LENGTH_LIMIT"))
                .andExpect(jsonPath("$.message").value("메모는 500자까지 적을 수 있어요."));
        as(PLUS).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("가".repeat(1500))))
                .andExpect(status().isCreated());
    }

    @Test
    void refusesANewMemoPastThePlanCountWith402() throws Exception {
        for (int i = 0; i < 30; i++) {
            memos.put(Memo.write(FREE, "메모 " + i, NOW));
        }

        as(FREE).perform(post("/v1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("하나 더")))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("MEMO_COUNT_LIMIT"))
                .andExpect(jsonPath("$.message").value("메모는 30개까지 남길 수 있어요."));
    }

    @Test
    void listsAPageWithTheTotalOnlyOnTheFirstPage() throws Exception {
        for (int i = 0; i < 3; i++) {
            memos.put(Memo.write(FREE, "메모 " + i, NOW.plusSeconds(i)));
        }

        String first = as(FREE).perform(get("/v1/memos").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].text").value("메모 2"))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cursor = new ObjectMapper().readTree(first).get("nextCursor").asText();

        as(FREE).perform(get("/v1/memos").param("cursor", cursor).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].text").value("메모 0"))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andExpect(jsonPath("$.totalElements").doesNotExist());
    }

    @Test
    void refusesABadPageSizeOrCursorWith400() throws Exception {
        as(FREE).perform(get("/v1/memos").param("size", "51")).andExpect(status().isBadRequest());
        as(FREE).perform(get("/v1/memos").param("size", "0")).andExpect(status().isBadRequest());
        as(FREE).perform(get("/v1/memos").param("cursor", "not-ours")).andExpect(status().isBadRequest());
    }

    @Test
    void getsEditsAndDeletesTheOwnersMemo() throws Exception {
        Memo memo = memos.put(Memo.write(FREE, "목요일", NOW.minusSeconds(3600)));

        as(FREE).perform(get("/v1/memos/{id}", memo.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("목요일"));
        as(FREE).perform(patch("/v1/memos/{id}", memo.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("금요일")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("금요일"))
                .andExpect(jsonPath("$.writtenAt").value("2026-09-28T03:00:00Z"));
        as(FREE).perform(delete("/v1/memos/{id}", memo.id())).andExpect(status().isNoContent());

        assertThat(memos.countByUserId(FREE)).isZero();
    }

    /** 남의 메모는 403이 아니라 404다. 있다는 것조차 알려 주지 않는다. */
    @Test
    void hidesAnotherUsersMemoBehind404() throws Exception {
        Memo someoneElses = memos.put(Memo.write(PLUS, "남의 메모", NOW));

        as(FREE).perform(get("/v1/memos/{id}", someoneElses.id())).andExpect(status().isNotFound());
        as(FREE).perform(patch("/v1/memos/{id}", someoneElses.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("바꿔 보기")))
                .andExpect(status().isNotFound());
        as(FREE).perform(delete("/v1/memos/{id}", someoneElses.id())).andExpect(status().isNotFound());

        assertThat(memos.findByIdAndUserId(someoneElses.id(), PLUS)).contains(someoneElses);
    }

    @Test
    void deletesTheChosenMemosAtOnceAndSkipsMissingOnes() throws Exception {
        Memo first = memos.put(Memo.write(FREE, "하나", NOW));
        Memo second = memos.put(Memo.write(FREE, "둘", NOW));
        Memo someoneElses = memos.put(Memo.write(PLUS, "남의 메모", NOW));

        as(FREE).perform(post("/v1/memos/delete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"" + first.id() + "\", \"" + second.id() + "\", \"" + UUID.randomUUID()
                                + "\", \"" + someoneElses.id() + "\"]}"))
                .andExpect(status().isNoContent());

        assertThat(memos.countByUserId(FREE)).isZero();
        assertThat(memos.countByUserId(PLUS)).isEqualTo(1);
    }

    private MockMvc as(UUID userId) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static String body(String text) {
        return "{\"text\": \"" + text + "\"}";
    }
}
