package com.jaeychoi.omnime.domain.admin.worker;

import java.util.List;

/** 이 프로세스에 올라와 있는 워커 목록. 워커를 끈 프로세스({@code omnime.worker.enabled=false})에서는 비어 있다. */
@FunctionalInterface
public interface KnownWorkers {

    List<KnownWorker> list();
}
