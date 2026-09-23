package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

/** 한 기능 묶음. {@code actions}의 순서가 화면 순서다. */
public record FeatureActionGroup(String group, List<FeatureAction> actions) {}
