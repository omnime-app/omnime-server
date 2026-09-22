package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.AcceptScheduleProposalRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.ScheduleProposalAcceptResponse;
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
                    "제안을 확정 일정에 반영하고 제안을 ACCEPTED로 바꾼다. 반영된 일정과, 반영하지 못한 대상을 함께 돌려준다. 본문은 선택이다 — 보내지 않거나 categoryId가 null이면 무카테고리 일정이 되고, 보내면 그 카테고리로 만든다. reminderMinutesBefore는 시작 몇 분 전에 알릴지를 담은 목록이고 0은 시작 시각이다. 비우거나 보내지 않으면 알림 없이 만든다. 변경·취소는 targetScheduleIds로 대상을 여러 개 고를 수 있고 고른 전부에 같은 명령이 적용된다(단수 targetScheduleId는 예전 클라이언트용이며 곧 지운다). 후보에 없는 id가 하나라도 섞이면 409이고 아무것도 반영되지 않는다. 일부 대상만 실패하면 나머지는 반영되고 실패한 것만 failures에 담겨 200으로 나간다. 대상이 전부 실패하면 그 사유가 그대로 오류로 나간다. 카테고리가 그 사용자의 것이 아니면 404이고 제안은 PENDING으로 남는다. 음수 오프셋은 400이다.")
    @ApiResponse(responseCode = "200", description = "수락 성공. 일부 대상은 실패했을 수 있다")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안·카테고리이거나 존재하지 않음. 대상 일정이 전부 사라진 경우도 포함")
    @ApiResponse(
            responseCode = "409",
            description =
                    "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED — 다시 할 일이 없다)이거나, 내놓지 않은 대상을 골랐거나, 대상을 정하지 못한 변경·취소")
    ScheduleProposalAcceptResponse accept(Jwt accessToken, UUID id, AcceptScheduleProposalRequest request);

    @Operation(summary = "제안 거절", description = "제안을 REJECTED로 바꾼다. 일정은 만들지 않는다.")
    @ApiResponse(responseCode = "204", description = "거절 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 수락하거나 거절한 제안 (code PROPOSAL_ALREADY_RESOLVED)")
    ResponseEntity<Void> reject(Jwt accessToken, UUID id);
}
