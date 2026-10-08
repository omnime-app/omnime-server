package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminBannedWordApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.word.AddBannedWords;
import com.jaeychoi.omnime.domain.admin.word.AddedBannedWords;
import com.jaeychoi.omnime.domain.admin.word.AdminBannedWord;
import com.jaeychoi.omnime.domain.admin.word.BannedWordDraft;
import com.jaeychoi.omnime.domain.admin.word.ListBannedWords;
import com.jaeychoi.omnime.domain.admin.word.RemoveBannedWord;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 금칙어 표. 목록은 {@code VIEWER}, 넣기·빼기는 {@code OPERATOR} 이상이고 고칠 때마다 감사 로그를 남긴다(유스케이스 안).
 *
 * <p>넣거나 빼면 이 서버의 걸러 내기는 곧바로 따르고, 다른 서버는 다음 새로 읽기(기본 5분)에서 따라온다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/banned-words")
public class AdminBannedWordController implements AdminBannedWordApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListBannedWords listBannedWords;
    private final AddBannedWords addBannedWords;
    private final RemoveBannedWord removeBannedWord;

    @Override
    @GetMapping
    public PageResult<AdminBannedWord> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return listBannedWords.list(q, category, new AdminPageRequest(page, size));
    }

    @Override
    @PostMapping
    public ResponseEntity<AddedBannedWords> add(
            @AuthenticationPrincipal Jwt admin,
            @Valid @RequestBody AddBannedWordsRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        AddedBannedWords result = addBannedWords.add(
                adminId,
                request.words().stream()
                        .map(word -> new BannedWordDraft(word.word(), word.category()))
                        .toList(),
                ClientIp.of(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remove(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        removeBannedWord.remove(adminId, id, ClientIp.of(httpRequest));
        return ResponseEntity.noContent().build();
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** @param words 1~200개. 규칙(빈 낱말·50자)은 유스케이스가 보고 400으로 답한다 */
    public record AddBannedWordsRequest(@NotNull @Size(max = 1000) List<@NotNull @Valid BannedWordRequest> words) {}

    /**
     * @param word 넣을 낱말. 서버가 띄어쓰기·문장부호를 빼고 소문자로 정리해 넣는다
     * @param category {@code PROFANITY}·{@code SEXUAL}·{@code HATE}·{@code SPAM}·{@code OTHER}. 비우면 {@code OTHER}
     */
    public record BannedWordRequest(@Size(max = 200) String word, @Size(max = 32) String category) {}
}
