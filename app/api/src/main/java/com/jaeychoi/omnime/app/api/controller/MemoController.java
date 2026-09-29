package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.MemoApiSpec;
import com.jaeychoi.omnime.domain.memo.DeleteMemo;
import com.jaeychoi.omnime.domain.memo.EditMemo;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.ListMemos;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.WriteMemo;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 메모장. 흐릿한 계획을 적어 두는 자리이고, 기기 사이에 맞추고 요금제 한도를 서버가 막으려고 서버에 둔다.
 *
 * <p>메모 한 장이 짧은 글 하나뿐이라 목록 한 줄과 상세가 같은 모양이다({@link MemoResponse}). 상세를 따로 두는 것은 id 하나만
 * 들고 그 메모를 여는 길이 있어야 해서다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/memos")
public class MemoController implements MemoApiSpec {

    private final ListMemos listMemos;
    private final GetMemo getMemo;
    private final WriteMemo writeMemo;
    private final EditMemo editMemo;
    private final DeleteMemo deleteMemo;

    @Override
    @GetMapping
    public MemoPageResponse list(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        CursorPage<Memo> page = listMemos.list(AuthenticatedUserId.of(accessToken), cursor, size);
        return new MemoPageResponse(
                page.content().stream().map(MemoResponse::from).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements().orElse(null));
    }

    @Override
    @GetMapping("/{id}")
    public MemoResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return MemoResponse.from(getMemo.get(AuthenticatedUserId.of(accessToken), id));
    }

    @Override
    @PostMapping
    public ResponseEntity<MemoResponse> write(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody MemoWriteRequest request) {
        Memo memo = writeMemo.write(AuthenticatedUserId.of(accessToken), request.text());
        return ResponseEntity.status(HttpStatus.CREATED).body(MemoResponse.from(memo));
    }

    @Override
    @PatchMapping("/{id}")
    public MemoResponse edit(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @RequestBody MemoEditRequest request) {
        return MemoResponse.from(editMemo.edit(AuthenticatedUserId.of(accessToken), id, request.text()));
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        deleteMemo.delete(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/delete")
    public ResponseEntity<Void> deleteAll(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody MemoDeleteRequest request) {
        deleteMemo.deleteAll(AuthenticatedUserId.of(accessToken), request.ids() == null ? List.of() : request.ids());
        return ResponseEntity.noContent().build();
    }

    /**
     * 이름을 {@code Request}로 두지 않는다 — springdoc은 중첩 record를 단순 이름으로 스키마에 올려 같은 이름이 둘이면 하나가
     * 덮인다({@link InquiryController.InquirySubmitRequest} 참고). 비었는지와 길이는 도메인이 본다(400·402) — 길이 한도가
     * 요금제마다 달라 {@code @Size}로 적을 수 없다.
     */
    public record MemoWriteRequest(String text) {}

    public record MemoEditRequest(String text) {}

    /** @param ids 지울 메모. 이미 없는 것은 건너뛴다 */
    public record MemoDeleteRequest(List<UUID> ids) {}

    /** @param writtenAt 쓴 시각. 고치면 고친 시각으로 바뀐다 — 목록 차례가 이것이다 */
    public record MemoResponse(UUID id, String text, Instant writtenAt) {

        static MemoResponse from(Memo memo) {
            return new MemoResponse(memo.id(), memo.text(), memo.writtenAt());
        }
    }

    /** {@code totalElements}는 첫 페이지에만 있다. 화면 머리의 "12/30"이 그 숫자다. */
    public record MemoPageResponse(
            List<MemoResponse> content, String nextCursor, boolean hasNext, Long totalElements) {}
}
