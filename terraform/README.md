# Terraform — GCP

> 실제로 올리는 **명령 순서**는 `deploy/RUNBOOK.md`에 있다. 이 문서는 왜 이렇게 생겼는지를 적는다.

**골격이다.** 인프라까지만 만들고 앱 배포·비밀값은 `TODO`로 남아 있다.

## 구성

역할마다 VM 한 대. prod 4대. **dev 환경은 아직 두지 않는다.**

```
                     ┌─────────────────────── VPC omnime ───────────────────────┐
                     │                                                          │
인터넷 ──80/443──▶  nginx ──8080──▶  app ──5432──▶  db                          │
                     │                  └──6379──▶  redis                       │
                     │  subnet prod 10.0.1.0/24                                 │
                     │  (dev용 10.0.2.0/24는 그때를 위해 비워 둔 자리)          │
                     └──────────────────────────────────────────────────────────┘
운영자 ──IAP 터널──▶ 모든 VM (22 / 5432 / 6379)
```

| 역할 | 사양 | 부트 | 데이터 디스크 | 스왑 | 외부 주소 |
|---|---|---|---|---|---|
| `nginx` | e2-micro | 20GB | 10GB — 인증서 | 2GB | **고정** (DNS가 가리킬 곳) |
| `app` | e2-micro | 20GB | 없음 — 상태가 없다 | **4GB** | **없음** |
| `db` | e2-micro | 20GB | 20GB `prevent_destroy` | 2GB | **없음** |
| `redis` | e2-micro | 20GB | 10GB — AOF | 2GB | **없음** |

### 바깥에서 보이는 것은 nginx 하나다

나머지 셋은 외부 주소가 **아예 없다.** 인바운드를 방화벽이 막는 것과 주소가 없는 것은 다르다 —
앞은 규칙 한 줄에 달려 있고, 뒤는 규칙을 잘못 고쳐도 노출될 주소 자체가 없다.

대신 **나가는 길**을 따로 내줘야 한다. 주소를 떼면 들어오는 길만 막히는 것이 아니다. `app`은
OpenRouter·APNs·소셜 로그인 토큰 엔드포인트를 부르고, 셋 다 `apt`와 `docker pull`을 해야 한다.
그 길이 Cloud NAT다. 외부 주소를 가진 `nginx`는 이 길을 쓰지 않고 자기 주소로 직접 나간다.

서브넷에 **Private Google Access**를 함께 켰다. 무료이고, Secret Manager와 Cloud Logging 트래픽이
NAT를 거치지 않아 데이터 처리 요금을 물지 않는다.

SSH는 그대로 IAP다 — **IAP TCP forwarding은 외부 IP가 없는 VM에 붙는 것이 원래 용도**라 이 구성과
오히려 잘 맞는다.

**가장 작은 사양으로 시작해서, 모자란 것이 드러난 자리만 올린다.** `envs/prod/main.tf`의 표에서
한 줄을 고쳐 apply하면 재부팅으로 끝난다.

**`app`만 e2-small이다.** e2-micro로 시작했다가 실측하고 올렸다. 임베딩 모델을 켜는 데 드는 상주
메모리가 베이스라인 대비 **+813MB**이고 그중 ~627MB가 힙 밖이다 — 여기 적혀 있던 "ONNX ~300m"은
실측의 3분의 1이었고, **토크나이저 하나가 ONNX 세션보다 더 든다**(+459MB vs +333MB)는 것을 그때는
몰랐다. 스프링 본체까지 합치면 ~1.2GB라 1GB에는 서지 못한다.

그 상태에서 실제로 일어난 일이 이것이다. 상주 사용량이 램을 넘으면 **스왑은 완충이 아니라 상시
통로가 되고**, JVM은 GC가 힙 전체를 훑어서 그 통로를 가장 나쁘게 쓴다. 그 위에 e2-micro의 기본
0.25 vCPU가 겹치면 모든 요청이 함께 느려지고 nginx가 기다리다 끊어 **모든 클라이언트가 실패를 받는다.**
배포 직후 첫 변경·취소 요청 한 번이 그 방아쇠였다. (예전에 여기 "nginx가 `max_fails`로 업스트림을 통째로
내린다"고 적었는데 틀렸다 — nginx 문서: 그룹에 서버가 하나뿐이면 `max_fails`·`fail_timeout`은 무시되고 그
서버는 빠지지 않는다. 끊는 것은 `proxy_read_timeout`이다.)

e2-small은 2GB에 0.5 vCPU다. 램은 여유가 생겼지만 **CPU는 여전히 공유 코어**라, 모델 첫 로드가
개발 머신보다 훨씬 오래 걸린다. 그것이 문제가 되면 다음 칸은 e2-medium(1 vCPU, 4GB)이다. **app은 2026-11-01에 e2-medium으로 올렸다** — e2-small에서 스왑 때문에 GC가 27초까지 멈췄다(`envs/prod/main.tf`의 app 칸).

**e2-small에서도 스왑은 늘 쓰인다(2026-10-23 실측).** 자바 프로세스 1.2GB 가운데 455MB가 스왑에 있었다.
힙 상한(60%)과 힙 밖의 모델, OS·도커·에이전트를 합치면 2GB를 넘는다. 2026-10-22 배포에서는 모델이 올라간
직후 앱이 57초 멈췄다 — readiness가 모델 준비를 기다리고, 올린 뒤 GC를 한 번 치르게 한 까닭이다
(`EmbeddingWarmUp`). GC 기록은 `/srv/log/gc.log`에 남는다.

**SentencePiece·readiness 뒤로는 스왑이 19MB다(2026-10-24 실측).** 자바 RSS 932MB, 가장 긴 GC는 준비 단계의
`System.gc()` 1.3초, 그 밖은 0.5초 아래. 힙은 GC 뒤 약 100MB만 남는데 상한이 1178MB(VM의 60%)라, 붐비면
다시 스왑으로 밀려날 수 있어 `-Xmx512m`으로 못 박았다(Dockerfile). **e2-medium(4GB)으로 올린 뒤 2026-11-06에
`-Xmx1g`로 올렸다** — 지금 약 1.6GB를 써서 힙을 다 채워도 2.1GB 안팎이고, 나머지는 모델 첫 로드의 순간 증가와 OS 몫이다.

부트 디스크는 넷 다 20GB다. OS만 두면 10GB로도 남지만 여기에 도커 이미지가 함께 산다 — 부트 jar
하나가 194MB고, 이전 판을 몇 개 들고 있는 것만으로 금세 찬다. **디스크가 차면 배포가 아니라 그 위에서
도는 것이 먼저 멈춘다.**

### 왜 한 대에서 넷으로 되돌렸나

이 디렉터리의 첫 판은 **prod 한 대에 컨테이너를 전부 얹는** 구성이었다. 그 편이 싸고, 그때는 무료
티어 안에 들어가는 것이 목표였다. 넷으로 나눈 이유는 둘이다.

- **무엇이 무엇에 닿는지를 방화벽으로 적을 수 있다.** 한 대 안에서는 전부 `localhost`라, "app만 DB에
  닿는다"가 코드에 적히지 않고 사람의 기억에 남는다.
- **하나가 램을 먹어도 나머지가 함께 죽지 않는다.** 임베딩 모델을 든 JVM과 Postgres가 2GB를 나눠
  쓰는 구성에서는, OOM 킬러가 무엇을 가져갈지 우리가 고르지 못한다.

대신 **무료 티어는 이 구성에서 의미가 없다.** 무료는 e2-micro 1대와 pd-standard 30GB(계정 합산)까지인데
여기는 VM 4대에 디스크 120GB이고, 무료가 되는 e2-micro 한 대도 서울에는 없다. 코드에 남아 있던 "무료 티어라서"라는 근거는 전부 걷어냈다.

### bastion을 두지 않은 이유

**IAP TCP forwarding이 그 일을 한다.** 방화벽이 IAP 대역(`35.235.240.0/20`)에만 22·5432·6379를 열고,
누가 그 터널을 열 수 있는지는 IAM(`roles/iap.tunnelResourceAccessor`)이 정한다. 22번은 인터넷에
열리지 않는다.

```bash
gcloud compute ssh omnime-prod-app --zone asia-northeast3-a --tunnel-through-iap
gcloud compute start-iap-tunnel omnime-prod-db 5432 --zone asia-northeast3-a --local-host-port=localhost:5432
```

bastion VM을 두면 이 기능과 겹치면서 패치할 기계가 하나 늘고, 외부 IP를 가진 SSH 진입점이 새로 생긴다.

### dev 환경을 두지 않은 이유

지금 확인해야 하는 것은 "운영에서 도는가"이고, 그것은 dev에서 확인되지 않는다. 두면 놀고 있는 VM이
한 대 늘고 패치할 기계도 한 대 는다. 서브넷 대역과 모듈은 그대로 두었으므로, 필요해지는 날
`envs/dev`를 되살리고 `subnets`에 한 줄을 더하면 된다.

### 리전이 서울인 이유

앱이 화면마다 서버를 부르므로 왕복 지연이 체감에 그대로 남는다. `us-central1`을 쓸 유일한 이유였던
무료 티어가 사라진 이상, 태평양을 건널 이유가 없다.

### 이미지 저장소는 Docker Hub

private 저장소 하나를 쓴다. GCP Artifact Registry도 후보였고 인증 면에서는 그쪽이 낫지만 — VM의
서비스 계정이 곧 자격이라 기계에 아무것도 두지 않아도 된다 — **Docker Hub는 GCP 밖에서도 그대로
쓰이고 무료 등급에 private 저장소가 하나 딸려 온다.**

대신 자격을 우리가 들어야 한다. **토큰은 기계 어디에도 적지 않는다.** Secret Manager에 두고, VM의
서비스 계정에 그 시크릿 하나만 읽을 권한을 준다. 기동 스크립트가 메타데이터 토큰으로 REST를 불러
값을 받아 `docker login --password-stdin`으로 넘긴다 — 프로세스 목록에도 셸 기록에도 남지 않는다.

계정 비밀번호가 아니라 **access token**을 넣는다. 저장소 읽기로 범위를 좁힐 수 있고 따로 폐기할 수 있다.

```bash
printf '%s' '<dockerhub access token>' | gcloud secrets versions add dockerhub-token --data-file=-
terraform -chdir=terraform/envs/prod apply -var project_id=<PROJECT> -var dockerhub_username=<ACCOUNT>
```

`dockerhub_username`을 비워 두면 로그인을 건너뛴다. public 이미지만 쓰는 동안에는 자격이 필요 없다.

**이미지를 계층으로 굽는 것이 여기서 값을 한다.** 부트 jar이 194MB이고 그중 `onnxruntime`만 93MB라,
한 층으로 구우면 코드 한 줄을 고쳐도 매번 194MB가 오간다. Spring Boot layered jar으로 나누면
거의 바뀌지 않는 의존성 층은 재사용되고 배포마다 몇 MB만 움직인다.

## 적용 순서

```bash
# 1. state 버킷. 딱 한 번, 로컬 state로.
terraform -chdir=terraform/bootstrap init
terraform -chdir=terraform/bootstrap apply -var project_id=<PROJECT>

# 2. VPC·방화벽·비밀값 그릇
terraform -chdir=terraform/envs/shared init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/shared apply -var project_id=<PROJECT>

# 3. 인스턴스
terraform -chdir=terraform/envs/prod init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/prod apply -var project_id=<PROJECT>
```

`shared`가 먼저다. `prod`는 서브넷과 `dockerhub-token` 시크릿을 **이름으로** 찾으므로 없으면 apply가
실패한다.

## 지켜야 할 것

- **비밀값을 tfvars에 넣지 않는다.** state에 평문으로 남는다. Secret Manager에 넣고 이름만 참조한다.
- **데이터 디스크에 `prevent_destroy`가 걸려 있다.** 지우려면 코드를 먼저 고쳐야 한다 —
  실수로 `destroy`가 DB를 가져가는 일을 막는 유일한 장치다.
- **예산 알림을 첫날 건다.** 크레딧은 자동으로 멈추지 않고 90일 뒤 그냥 청구로 넘어간다.
- 사양을 바꾸는 것은 `envs/prod/main.tf`의 `instances` 표 한 줄이다. `allow_stopping_for_update`가
  켜져 있어 재부팅으로 끝난다.

## 비용

VM 4대(전부 e2-micro) + 디스크 120GB + 외부 주소 4개로 **대략 월 $45~55**를 예상한다. 정확한 값은 리전·환율·실제
사용량에 따라 달라지므로 **가격 계산기로 확인하고 예산 알림을 걸어 실제 청구로 검증한다.** 크레딧
$300은 90일까지다.

줄일 곳을 미리 적어 둔다.
- 이미 가장 작은 사양이다.
- **Cloud NAT 비용은 확인해야 한다.** GCP는 AWS와 과금 모델이 다르다 — 게이트웨이당 정액이 아니라
  **쓰는 VM 수에 비례하는 시간당 요금(32대 상한)** + GiB당 데이터 처리 + NAT가 쓰는 외부 IP 요금이다.
  여기는 VM 3대라 맨 아래 구간이고, 외부 주소는 셋을 없애고 하나가 생기므로 순증이 아니다.
  그래도 **계산기로 실제 값을 보고 예산 알림으로 검증한다.**
- 외부 주소 4개 중 셋은 바깥으로 나가는 길로만 쓴다. Cloud NAT로 묶을 수 있지만 게이트웨이 하나가
  주소 넷보다 비싸서 이 규모에서는 손해다.

## 남은 TODO

- **인증서 갱신 타이머.** 발급과 켜기는 `deploy/RUNBOOK.md` 8단계로 끝나고 인증서는
  `/srv/letsencrypt`(데이터 디스크)에 남아 VM을 갈아끼워도 살아남는다. 90일 갱신만 아직 사람이 돌린다.
- `envs/shared` — Secret Manager 껍데기
- 앱 배포 경로 (Terraform이 하지 않는다)
- `startup.sh`의 역할별 컨테이너 기동
