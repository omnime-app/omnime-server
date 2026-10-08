package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminBannedWordController.AddBannedWordsRequest;
import com.jaeychoi.omnime.domain.admin.word.AddedBannedWords;
import com.jaeychoi.omnime.domain.admin.word.AdminBannedWord;
import com.jaeychoi.omnime.support.common.PageResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminBannedWordApiSpec {

    @Operation(
            summary = "금칙어 목록",
            description =
                    """
                    살아 있는(빼지 않은) 금칙어를 최근에 넣은 차례로. q는 낱말의 부분 일치(서버가 같은 정리를 거쳐 찾는다),
                    category는 PROFANITY·SEXUAL·HATE·SPAM·OTHER 중 하나. page는 0부터, size는 기본 20·최대 50.
                    word는 정리한 모양(글자·숫자만, 소문자)이다 — 모임 이름·설명, 닉네임, 모임 일정·일정 조율·공유 일정
                    제목을 같은 정리를 거쳐 부분 일치로 막는다. 기본 낱말(createdBy가 비어 있음)은 마이그레이션이 심었다.
                    VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 category거나 page·size가 틀림")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    PageResult<AdminBannedWord> list(Jwt admin, String q, String category, int page, Integer size);

    @Operation(
            summary = "금칙어 넣기(하나 또는 여럿)",
            description =
                    """
                    words 1~200개, 낱말은 50자까지. 서버가 정리한 모양으로 넣고, 이미 살아 있는 낱말(같은 요청 안의 중복
                    포함)은 그대로 두고 skipped에 싣는다. 뺐던 낱말은 같은 줄을 되살린다. 하나라도 틀리면 아무것도 넣지
                    않는다. 이 서버는 곧바로, 다른 서버는 5분 안에 새 낱말로 막는다. OPERATOR 이상, 감사 로그(ADD_BANNED_WORDS).
                    """)
    @ApiResponse(responseCode = "201", description = "넣음 — added(넣거나 되살린 줄)와 skipped(그대로 둔 낱말)")
    @ApiResponse(responseCode = "400", description = "비었거나, 200개를 넘거나, 50자를 넘거나, 글자가 없거나, 모르는 category")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 넣을 수 없다)")
    ResponseEntity<AddedBannedWords> add(Jwt admin, AddBannedWordsRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "금칙어 빼기",
            description =
                    """
                    줄은 남기고 뺀 때만 적는다 — 다시 넣으면 같은 줄이 살아난다. OPERATOR 이상, 감사 로그(REMOVE_BANNED_WORD).
                    """)
    @ApiResponse(responseCode = "204", description = "뺌")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 낱말이 없거나 이미 뺐다")
    ResponseEntity<Void> remove(Jwt admin, UUID id, HttpServletRequest httpRequest);
}
