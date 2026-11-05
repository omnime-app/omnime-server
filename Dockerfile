# syntax=docker/dockerfile:1

# ── 1단계 · 층 나누기 ────────────────────────────────────────────────────────────
#
# **여기서 Gradle을 돌리지 않는다.** 이미지 안에서 빌드하면 CI가 애써 만들어 둔 Gradle 캐시를 쓸 수
# 없어, 이미지를 구울 때마다 의존성을 다시 받고 25개 모듈을 다시 컴파일한다. jar은 CI가 이미 만든
# 것을 받는다 — 그 대신 이 이미지는 `./gradlew :app:api:bootJar`이 먼저 돌아야 구워진다.
#
# 층을 나누는 이유는 이 저장소의 jar이 194MB이고 그중 193MB가 의존성이기 때문이다. 한 층으로 구우면
# 코드 한 줄을 고쳐도 매 배포에 194MB가 오간다. 나누면 실제로 움직이는 것은 2MB뿐이다.
#
#   dependencies          193M   빌드 파일을 안 건드리는 한 그대로
#   spring-boot-loader    604K
#   snapshot-dependencies    0B
#   application           2.0M   ← 배포마다 바뀌는 것
FROM eclipse-temurin:21-jre AS layers

WORKDIR /build
COPY app/api/build/libs/*.jar app.jar
# 뽑아낼 자리는 비어 있어야 한다. jar이 있는 디렉터리를 그대로 주면 거부한다.
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ── 2단계 · 실행 ────────────────────────────────────────────────────────────────
#
# distroless가 아니라 JRE 이미지를 쓴다. 관리형이 아니라 우리 VM 위에서 도는 컨테이너라, 무슨 일이
# 생겼을 때 `docker exec`으로 들어가 볼 수 있는 편이 실질적이다.
FROM eclipse-temurin:21-jre

# curl은 아래 HEALTHCHECK가 쓰고, 들어가서 확인할 때도 쓴다. 그것 말고는 아무것도 더 깔지 않는다.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# 컨테이너가 뚫렸을 때 잃는 것을 줄인다. 앱은 자기 파일을 읽기만 하므로 소유권을 옮길 필요가 없다.
RUN useradd --system --uid 1001 --create-home --shell /usr/sbin/nologin omnime

WORKDIR /app

# **덜 바뀌는 것부터 넣는다.** 순서가 뒤집히면 층을 나눈 의미가 없어진다 — 위층이 바뀌면 아래층은
# 내용이 같아도 다시 만들어지고 다시 올라간다.
COPY --from=layers /build/extracted/dependencies/ ./
COPY --from=layers /build/extracted/spring-boot-loader/ ./
COPY --from=layers /build/extracted/snapshot-dependencies/ ./
COPY --from=layers /build/extracted/application/ ./

# GC 기록을 쓸 자리. 운영은 여기에 데이터 디스크(/srv/log)를 얹는다 — 그 밖에서 띄워도 JVM이 기록 파일을
# 열지 못해 서지 않는 일이 없게 이미지에 만들어 둔다.
RUN mkdir -p /var/log/omnime && chown omnime /var/log/omnime

USER omnime
EXPOSE 8080

# **힙은 1GB로 못 박는다**(2026-11-06, 512MB → 1GB). 비율(MaxRAMPercentage=60)로 두었더니 컨테이너에 한도가 없어 VM 전체
# 1.96GB의 60%인 1178MB가 상한이 됐다. 임베딩 모델은 힙 밖(onnxruntime 네이티브 메모리, -Xmx가 세지
# 않는다)에서 600MB 남짓을 쓰므로, 힙이 상한까지 크면 둘이 합쳐 VM을 넘고 스왑으로 밀려난다.
# 2026-10-23 배포 뒤 하루 기록: GC 뒤 남는 힙 약 100MB, 비우기 직전 최대 285MB — 512MB면 두 배 가까운 여유다.
# VM 사양을 바꾸면 이 값도 다시 본다. 2026-11-01에 VM을 e2-medium(4GB)으로 올린 뒤 GCP 지표로 약 1.6GB를 쓴다 —
# 힙을 1GB까지 채워도 2.1GB 안팎이고, 나머지는 임베딩 모델을 처음 읽을 때의 순간 증가와 OS 몫이다. 1.5GB 이상은
# 그 여유가 줄어 두지 않는다. 관리자 화면이 가끔 느린 원인 후보라 올린다(확정된 원인은 아니다 — gc.log로 확인한다).
#
# ExitOnOutOfMemoryError를 켜는 이유는, 힙이 모자란 JVM은 살아 있어도 아무 일을 못 하면서 헬스체크만
# 통과하기 때문이다. 죽어야 다시 뜬다.
#
# **GC 기록을 늘 남긴다.** 2026-10-22 배포 직후 앱이 57초 멈췄는데 GC 정지였는지 증명할 기록이 없었다. 멈춤의
# 길이와 GC 뒤에 남는 힙(힙 상한을 정할 근거)이 여기 남는다. 10MB 다섯 개를 돌려 쓴다.
ENV JAVA_OPTS="-Xmx1g -XX:+ExitOnOutOfMemoryError -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/tmp -Xlog:gc*,safepoint:file=/var/log/omnime/gc.log:time,uptime,level,tags:filecount=5,filesize=10m"

# **liveness를 본다. 통합 health가 아니다.** 통합 쪽에는 DB와 Redis가 들어 있어서, Postgres가 잠깐
# 흔들리면 멀쩡한 앱이 unhealthy가 되고 재시작 정책에 따라 죽는다. DB가 돌아오지 않은 채로 재시작해
# 봐야 또 unhealthy라 재시작만 반복한다 — 재시작이 고치지 못하는 것을 재시작으로 답하는 꼴이다.
#
# "지금 요청을 받아도 되는가"(readiness)는 컨테이너가 아니라 로드밸런서가 물을 질문이다.
#
# start-period가 긴 이유는 이 앱이 기동하며 임베딩 모델을 읽고 마이그레이션을 돌리기 때문이다.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=3 \
    CMD curl -fsS http://localhost:8080/actuator/health/liveness || exit 1

# `exec`이 셸을 대신 세워 java가 PID 1이 된다. 이것이 없으면 `docker stop`의 SIGTERM이 셸에서 멈춰
# 앱이 정리할 틈 없이 SIGKILL로 죽는다.
#
# **띄우는 쪽은 기다릴 시간을 늘려 줘야 한다.** 신호를 받은 앱은 (1) 받아 둔 HTTP 요청을 비우고
# (2) 워커가 돌던 잡을 끝낸다. 두 단계가 차례로 일어나 1분 가까이 걸릴 수 있는데 docker의 기본
# 유예는 10초다. compose라면 `stop_grace_period: 90s`.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]
