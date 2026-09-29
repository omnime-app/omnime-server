package com.jaeychoi.omnime.domain.interpretation.ai.usage;

/** AI를 부를 때마다 한 줄씩 남기는 장부. 지우거나 고치지 않고 쌓기만 한다. */
public interface AiUsageLedger {

    void record(AiUsageEntry entry);
}
