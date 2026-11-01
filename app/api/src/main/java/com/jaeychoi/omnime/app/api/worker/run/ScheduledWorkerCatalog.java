package com.jaeychoi.omnime.app.api.worker.run;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import com.jaeychoi.omnime.domain.admin.worker.KnownWorker;
import com.jaeychoi.omnime.domain.admin.worker.KnownWorkers;
import com.jaeychoi.omnime.domain.admin.worker.WorkerKind;

import lombok.extern.slf4j.Slf4j;

/**
 * 이 프로세스에 올라와 있는 워커 목록 — 기록이 아직 없는 워커도 표에 줄이 서게 한다(콘솔의 "기록 시작 전").
 *
 * <p>정기 작업은 기동이 끝날 때 한 번, 우리 빈의 {@code @Scheduled} 메서드를 훑어 정한다. 이름은 {@link WorkerRunObservationHandler}가 기록에 쓰는
 * 것과 같은 {@code <클래스>.<메서드>}다. 상주 워커는 올라온 루프({@link ResidentLoops})와 상시 연결({@link ResidentHeartbeatWriter})이다.
 */
@Slf4j
@Component
public class ScheduledWorkerCatalog implements KnownWorkers, SmartInitializingSingleton {

    private static final String OUR_PACKAGE = "com.jaeychoi.omnime.";

    private final ConfigurableListableBeanFactory beans;
    private final ResidentHeartbeatWriter residents;

    private volatile List<KnownWorker> scheduled = List.of();

    public ScheduledWorkerCatalog(ConfigurableListableBeanFactory beans, ResidentHeartbeatWriter residents) {
        this.beans = beans;
        this.residents = residents;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<KnownWorker> found = new ArrayList<>();
        for (String name : beans.getBeanDefinitionNames()) {
            Class<?> type = beans.getType(name, false);
            if (type == null) {
                continue;
            }
            Class<?> userType = ClassUtils.getUserClass(type);
            if (!userType.getName().startsWith(OUR_PACKAGE)) {
                continue;
            }
            Map<Method, Set<Scheduled>> methods = MethodIntrospector.selectMethods(
                    userType, (MethodIntrospector.MetadataLookup<Set<Scheduled>>) method -> {
                        Set<Scheduled> annotations =
                                AnnotatedElementUtils.getMergedRepeatableAnnotations(method, Scheduled.class);
                        return annotations.isEmpty() ? null : annotations;
                    });
            methods.forEach((method, annotations) -> found.add(new KnownWorker(
                    userType.getSimpleName() + "." + method.getName(),
                    WorkerKind.SCHEDULED,
                    interval(annotations.iterator().next()))));
        }
        scheduled = List.copyOf(found);
    }

    @Override
    public List<KnownWorker> list() {
        List<KnownWorker> all = new ArrayList<>(scheduled);
        ResidentLoops.names().forEach(name -> all.add(new KnownWorker(name, WorkerKind.RESIDENT, Optional.empty())));
        residents.streamNames().forEach(name -> all.add(new KnownWorker(name, WorkerKind.RESIDENT, Optional.empty())));
        return all;
    }

    /** fixedDelay만 읽는다(이 저장소의 주기 작업은 전부 그것이다). 못 읽으면 비워 둔다 — 표의 주기 칸이 비는 것뿐이다. */
    private Optional<Duration> interval(Scheduled scheduled) {
        try {
            if (StringUtils.hasText(scheduled.fixedDelayString())) {
                String value = beans.resolveEmbeddedValue(scheduled.fixedDelayString());
                return Optional.of(
                        DurationStyle.detectAndParse(value, scheduled.timeUnit().toChronoUnit()));
            }
            if (scheduled.fixedDelay() >= 0) {
                return Optional.of(
                        Duration.of(scheduled.fixedDelay(), scheduled.timeUnit().toChronoUnit()));
            }
        } catch (RuntimeException unreadable) {
            log.debug(
                    "worker interval could not be read: {}",
                    unreadable.getClass().getName());
        }
        return Optional.empty();
    }
}
