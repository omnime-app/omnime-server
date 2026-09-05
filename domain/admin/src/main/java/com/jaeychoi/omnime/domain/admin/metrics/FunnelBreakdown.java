package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/**
 * 한 이벤트를 속성 값별로 쪼갠 것. "추가 버튼을 눌렀다" 다음에 무엇을 골랐는지가 여기서 갈린다.
 *
 * <p><b>어떤 이벤트의 어떤 키를 쪼갤지는 서버가 정한다.</b> 콘솔이 그 목록을 들고 있으면 축을 하나
 * 더할 때마다 콘솔을 배포해야 한다.
 */
public record FunnelBreakdown(String name, String key, List<FunnelValueCount> values) {}
