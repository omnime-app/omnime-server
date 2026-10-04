package com.jaeychoi.omnime.app.api.controller;

import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 사진이 아무에게도 없는 {@link PeoplePhotos}. 프로필 사진과 관계없는 컨트롤러 시험이 조립을 한 줄로 끝내려고 쓴다. */
final class NoPeoplePhotos {

    private NoPeoplePhotos() {}

    static PeoplePhotos create() {
        InMemoryAssetRepository assets = new InMemoryAssetRepository();
        return new PeoplePhotos(
                new InMemoryUsers(),
                new GetAssetReadUrl(assets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()));
    }
}
