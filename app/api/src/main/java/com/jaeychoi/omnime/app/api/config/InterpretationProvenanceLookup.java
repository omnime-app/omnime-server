package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.RequiredArgsConstructor;

/**
 * "이 일정, 어디서 나왔지"에 답할 재료를 모은다. {@code domain:interpretation}과 {@code domain:asset}을
 * 엮는 유일한 지점이다 — 두 도메인은 서로를 알지 못하고, 제안은 자산 id만 들고 있다.
 *
 * <p><b>여기서 읽기 주소를 만들지 않는다.</b> 목록에 실린 제안마다 presigned URL을 발급하면 사용자가
 * 스쳐 지나간 행의 사진까지 전부 서명해 나눠 주게 된다. 주소는 앱이 실제로 그 사진을 볼 때
 * {@code GET /v1/assets/{id}/read-url}로 따로 받아 간다.
 *
 * <p>자산 조회는 언제나 소유자까지 함께 확인한다. 지워진 자산이나 남의 자산 id는 결과에서 빠질 뿐
 * 오류가 아니다 — 오래된 링크 하나가 목록 전체를 실패시키면 안 된다.
 */
@RequiredArgsConstructor
public class InterpretationProvenanceLookup {

    private final ScheduleProposalRepository proposals;
    private final AssetRepository assets;

    /** 확정 일정이 가리키는 해석의 근거. 손으로 만든 일정은 해석이 없어 비어 있다. */
    public Optional<Provenance> ofInterpretation(UUID userId, UUID interpretationId) {
        if (interpretationId == null) {
            return Optional.empty();
        }
        return proposals
                .findByIdAndUserId(interpretationId, userId)
                .map(proposal ->
                        new Provenance(proposal.originalMessage(), assetsOf(userId, proposal.sourceAssetIds())));
    }

    public List<Asset> assetsOf(UUID userId, Collection<UUID> assetIds) {
        if (assetIds.isEmpty()) {
            return List.of();
        }
        return inRequestedOrder(assetIds, assets.findAllByIdInAndUserId(assetIds, userId));
    }

    /**
     * 요청이 올린 사진. 제안이 아니라 <b>잡의 객체 키</b>에서 찾는다.
     *
     * <p>제안을 거쳐 찾으면 일정을 찾지 못한 요청에는 근거가 없다 — 사진을 올렸는데 AI가 아무것도
     * 읽어 내지 못한 그 경우야말로 "내가 뭘 올렸더라"를 확인해야 하는 자리다.
     *
     * <p>지워진 자산은 결과에서 빠질 뿐 오류가 아니다.
     */
    public List<Asset> assetsOfObjectKeys(UUID userId, List<String> objectKeys) {
        return objectKeys.stream()
                .map(key -> assets.findByObjectKeyAndUserId(key, userId))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * 인박스 목록용. 올라온 제안 전체의 자산을 <b>한 번에</b> 읽는다 — 제안마다 따로 물으면 사진 한
     * 장에서 나온 다섯 건이 질의 다섯 개가 된다.
     */
    public Map<UUID, List<Asset>> assetsByProposal(UUID userId, List<ScheduleProposal> found) {
        Collection<UUID> allIds = found.stream()
                .flatMap(proposal -> proposal.sourceAssetIds().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (allIds.isEmpty()) {
            return Map.of();
        }
        List<Asset> loaded = assets.findAllByIdInAndUserId(allIds, userId);
        return found.stream()
                .filter(proposal -> !proposal.sourceAssetIds().isEmpty())
                .collect(Collectors.toMap(
                        ScheduleProposal::id, proposal -> inRequestedOrder(proposal.sourceAssetIds(), loaded)));
    }

    /**
     * 순서는 사용자가 사진을 고른 순서다. 저장소가 어떤 차례로 돌려주든 링크에 적힌 차례로 다시
     * 세운다.
     */
    private static List<Asset> inRequestedOrder(Collection<UUID> assetIds, List<Asset> loaded) {
        Map<UUID, Asset> byId = loaded.stream().collect(Collectors.toMap(Asset::id, Function.identity()));
        return assetIds.stream().map(byId::get).filter(Objects::nonNull).toList();
    }

    /** 사용자에게 보여 줄 근거 한 벌 — 입력 원문과 그때 함께 올린 사진들. */
    public record Provenance(String originalMessage, List<Asset> assets) {}
}
