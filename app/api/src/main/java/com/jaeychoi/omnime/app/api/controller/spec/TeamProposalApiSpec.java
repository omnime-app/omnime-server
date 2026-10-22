package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.CreateTeamScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamScheduleRowResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "TeamProposal", description = "모임의 AI가 찾은 일정 — 모임에 연동한 메신저에서 찾은 새 일정 제안")
public interface TeamProposalApiSpec {

    @Operation(
            summary = "AI가 찾은 일정",
            description = "멤버 누구나 본다. 진행 중인 모임의 확인을 기다리는 모임 제안, 새것부터. 끝난 모임·삭제 대기 모임은 빈 목록이다."
                    + " 줄은 AI 탭 제안과 같은 모양이고 team(모임 꼬리표)·source(메신저·방 이름)가 차 있다. 모임 제안은 새 일정(CREATE)만 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임. code=TEAM_NOT_FOUND")
    List<ScheduleProposalResponse> list(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "모임 일정으로",
            description = "멤버가 채워진 폼을 고쳐 저장한다. 몸통과 응답은 모임 일정 만들기(POST /v1/teams/{teamId}/schedules)와 같다"
                    + "(participantsCanEdit도 같고 비우면 false)."
                    + " 만든 사람은 누른 멤버이고 일정에 출처(메신저·방)와 원본 제안이 남는다. 제안은 수락으로 바뀌어 모두에게서 사라진다."
                    + " 다른 멤버가 먼저 처리했으면 409 PROPOSAL_ALREADY_HANDLED. 모임 일정을 만들 수 없으면(끝나는 날 뒤 등) 제안은 그대로 남는다."
                    + " 여정이면 courseStops도 일정과 한 번에 적는다(코스가 기간 밖이면 일정도 만들지 않는다)."
                    + " AI 대화에서 이 모임을 골라 요청한 제안(개인 목록·대화에 team 꼬리표를 달고 나온다)도 같은 길이다 — 요청한 사람만 처리하고"
                    + " 다른 멤버에게는 404다.")
    @ApiResponse(responseCode = "201", description = "만든 모임 일정")
    @ApiResponse(responseCode = "400", description = "모임 일정 칸이 규칙에 맞지 않는다")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나(TEAM_NOT_FOUND) 이 모임의 제안이 아니다")
    @ApiResponse(
            responseCode = "409",
            description = "이미 처리됐다(PROPOSAL_ALREADY_HANDLED) 또는 끝나는 날 뒤다(TEAM_SCHEDULE_AFTER_END)")
    @ApiResponse(responseCode = "410", description = "진행 중이 아닌 모임. code=TEAM_ENDED")
    ResponseEntity<TeamScheduleRowResponse> accept(
            Jwt accessToken, UUID teamId, UUID id, CreateTeamScheduleRequest request);

    @Operation(
            summary = "무시",
            description = "멤버 누구나. 제안을 거절로 적어 모두에게서 사라진다. 다른 멤버가 먼저 처리했으면 409 PROPOSAL_ALREADY_HANDLED."
                    + " AI 대화에서 이 모임을 골라 요청한 제안은 요청한 사람만 무시한다.")
    @ApiResponse(responseCode = "204", description = "무시함")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나(TEAM_NOT_FOUND) 이 모임의 제안이 아니다")
    @ApiResponse(responseCode = "409", description = "이미 처리됐다. code=PROPOSAL_ALREADY_HANDLED")
    @ApiResponse(responseCode = "410", description = "진행 중이 아닌 모임. code=TEAM_ENDED")
    ResponseEntity<Void> dismiss(Jwt accessToken, UUID teamId, UUID id);
}
