package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.AcceptScheduleProposalRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "ScheduleProposal", description = "AI Inbox. AI가 찾아낸 일정 제안 조회·수락·거절")
public interface ScheduleProposalApiSpec {

    @Operation(summary = "제안 목록 조회", description = "해당 상태의 제안을 최신순으로 전부 반환한다. status를 주지 않으면 PENDING이다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<ScheduleProposalResponse> list(Jwt accessToken, ProposalStatus status);

    @Operation(
            summary = "제안 수락",
            description =
                    "제안으로 확정 일정을 만들고 제안을 ACCEPTED로 바꾼다. 만들어진 일정을 돌려준다. 본문은 선택이다 — 보내지 않거나 categoryId가 null이면 무카테고리 일정이 되고, 보내면 그 카테고리로 만든다. reminderMinutesBefore는 시작 몇 분 전에 알릴지를 담은 목록이고 0은 시작 시각이다. 비우거나 보내지 않으면 알림 없이 만든다. 카테고리가 그 사용자의 것이 아니면 404이고 제안은 PENDING으로 남는다. 음수 오프셋은 400이다.")
    @ApiResponse(responseCode = "200", description = "수락 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안·카테고리이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 수락하거나 거절한 제안")
    ScheduleResponse accept(Jwt accessToken, UUID id, AcceptScheduleProposalRequest request);

    @Operation(summary = "제안 거절", description = "제안을 REJECTED로 바꾼다. 일정은 만들지 않는다.")
    @ApiResponse(responseCode = "204", description = "거절 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 수락하거나 거절한 제안")
    ResponseEntity<Void> reject(Jwt accessToken, UUID id);
}
