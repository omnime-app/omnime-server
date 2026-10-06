package com.jaeychoi.omnime.domain.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssetRepository {

    Asset save(Asset asset);

    /**
     * 소유자를 보지 않고 찾는다. <b>읽는 사람이 볼 자격이 있는지를 부르는 쪽이 이미 확인한 자리에서만 쓴다</b> — 모임 사진처럼
     * 멤버이 남(모임장)이 올린 자산을 보는 경우다.
     */
    Optional<Asset> findById(UUID id);

    /** 소유자까지 함께 확인한다. 다른 사용자의 asset이면 빈 값이다. */
    Optional<Asset> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 객체 키로 찾는다. 소유자까지 함께 확인한다 — 객체 키는 클라이언트가 요청 본문에 담아 보내는
     * 값이라, 남의 키를 적어 보내는 것을 여기서 걸러야 한다.
     */
    Optional<Asset> findByObjectKeyAndUserId(String objectKey, UUID userId);

    /**
     * 여러 건을 한 번에 읽는다. 목록 응답이 제안마다 질의를 따로 내지 않게 하려고 있다. 없는 id와
     * 다른 사용자의 id는 결과에서 빠질 뿐 오류가 아니다 — 지워진 자산을 참조하는 오래된 링크가 목록
     * 전체를 실패시키면 안 된다.
     */
    List<Asset> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId);

    /**
     * 여러 건을 소유자를 보지 않고 한 번에 읽는다. {@link #findById}처럼 <b>읽는 사람이 볼 자격을 부르는 쪽이 이미 가린 자리에서만</b>
     * 쓴다 — 사람 목록의 프로필 사진이 그렇다. 없는 id는 결과에서 빠질 뿐이다.
     */
    List<Asset> findAllByIdIn(Collection<UUID> ids);

    /**
     * 이 자산을 아직 무언가가 가리키는지 — 모임 대표 사진, 해석에 넣은 사진, 누군가의 프로필 사진. 한 번 올린 자산을 여러 자리에 쓸 수
     * 있어서, 한 자리에서 빠졌다고 지우면 다른 자리의 사진이 함께 사라진다.
     */
    boolean isReferenced(UUID id);

    /** 자산 행 하나를 지운다. 없으면 아무 일도 하지 않는다. 저장소의 파일은 부르는 쪽이 먼저 지운다. */
    void deleteById(UUID id);

    /** 한 사용자의 자산 전부. 탈퇴 계정을 지울 때 저장소에 남은 파일을 찾으려고 쓴다. */
    List<Asset> findAllByUserId(UUID userId);
}
