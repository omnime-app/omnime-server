package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.TeamJoinRequestApiSpec;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.DeclineJoinRequest;
import com.jaeychoi.omnime.domain.team.join.ListJoinRequests;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

import lombok.RequiredArgsConstructor;

/** 가입 신청 — 모임장의 받기·거절, 신청한 사람의 취소. */
@RequiredArgsConstructor
@RestController
public class TeamJoinRequestController implements TeamJoinRequestApiSpec {

    private final ListJoinRequests listJoinRequests;
    private final AcceptJoinRequest acceptJoinRequest;
    private final DeclineJoinRequest declineJoinRequest;
    private final CancelJoinRequest cancelJoinRequest;
    private final TeamLookups lookups;

    @Override
    @GetMapping("/v1/teams/{id}/join-requests")
    public List<TeamJoinRequestResponse> list(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        List<TeamJoinRequest> requests = listJoinRequests.list(AuthenticatedUserId.of(accessToken), id);
        List<UUID> people = requests.stream().map(TeamJoinRequest::userId).toList();
        Map<UUID, String> names = lookups.namesOf(people);
        Map<UUID, AssetReadUrl> photos = lookups.photosOf(people);
        return requests.stream()
                .map(request -> {
                    PersonPhoto photo = PersonPhoto.of(photos, request.userId());
                    return new TeamJoinRequestResponse(
                            request.id(),
                            request.userId(),
                            names.get(request.userId()),
                            photo.url(),
                            photo.expiresAt(),
                            TeamController.utc(request.createdAt()));
                })
                .toList();
    }

    @Override
    @PostMapping("/v1/teams/{id}/join-requests/{requestId}/accept")
    public ResponseEntity<Void> accept(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID requestId) {
        acceptJoinRequest.accept(AuthenticatedUserId.of(accessToken), id, requestId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/teams/{id}/join-requests/{requestId}/decline")
    public ResponseEntity<Void> decline(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID requestId) {
        declineJoinRequest.decline(AuthenticatedUserId.of(accessToken), id, requestId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/v1/team-join-requests/{requestId}")
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID requestId) {
        cancelJoinRequest.cancel(AuthenticatedUserId.of(accessToken), requestId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 기다리는 가입 신청 하나, 신청한 차례.
     *
     * @param name 신청한 사람의 닉네임. 익명화된 사람이면 비어 있다
     * @param photoUrl 프로필 사진의 만료 주소({@code photoUrlExpiresAt}까지). 사진이 없거나 탈퇴한 사람이면 비어 있다
     */
    public record TeamJoinRequestResponse(
            UUID requestId,
            UUID userId,
            String name,
            String photoUrl,
            OffsetDateTime photoUrlExpiresAt,
            OffsetDateTime createdAt) {}
}
