# Terraform — GCP

**골격이다.** 인프라까지만 만들고 앱 배포·비밀값은 `TODO`로 남아 있다.

## 구성

역할마다 VM 한 대. prod 4대, dev 1대.

```
                     ┌─────────────────────── VPC omnime ───────────────────────┐
                     │                                                          │
인터넷 ──80/443──▶  nginx ──8080──▶  app ──5432──▶  db                          │
                     │                  └──6379──▶  redis                       │
                     │  subnet prod 10.0.1.0/24                                 │
                     │  subnet dev  10.0.2.0/24  →  omnime-dev (한 대에 전부)   │
                     └──────────────────────────────────────────────────────────┘
운영자 ──IAP 터널──▶ 모든 VM (22 / 5432 / 6379)
```

| 역할 | 사양 | 데이터 디스크 | 외부 주소 |
|---|---|---|---|
| `nginx` | e2-micro | 10GB — 인증서 | **고정** (DNS가 가리킬 곳) |
| `app` | e2-small | 없음 — 상태가 없다 | 임시 |
| `db` | e2-small | 20GB `prevent_destroy` | 임시 |
| `redis` | e2-micro | 10GB — AOF | 임시 |

### 왜 한 대에서 넷으로 되돌렸나

이 디렉터리의 첫 판은 **prod 한 대에 컨테이너를 전부 얹는** 구성이었다. 그 편이 싸고, 그때는 무료
티어 안에 들어가는 것이 목표였다. 넷으로 나눈 이유는 둘이다.

- **무엇이 무엇에 닿는지를 방화벽으로 적을 수 있다.** 한 대 안에서는 전부 `localhost`라, "app만 DB에
  닿는다"가 코드에 적히지 않고 사람의 기억에 남는다.
- **하나가 램을 먹어도 나머지가 함께 죽지 않는다.** 임베딩 모델을 든 JVM과 Postgres가 2GB를 나눠
  쓰는 구성에서는, OOM 킬러가 무엇을 가져갈지 우리가 고르지 못한다.

대신 **무료 티어는 이 구성에서 의미가 없다.** 무료는 e2-micro 1대와 pd-standard 30GB(계정 합산)까지인데
여기는 VM 4대에 디스크 80GB다. 코드에 남아 있던 "무료 티어라서"라는 근거는 전부 걷어냈다.

### bastion을 두지 않은 이유

**IAP TCP forwarding이 그 일을 한다.** 방화벽이 IAP 대역(`35.235.240.0/20`)에만 22·5432·6379를 열고,
누가 그 터널을 열 수 있는지는 IAM(`roles/iap.tunnelResourceAccessor`)이 정한다. 22번은 인터넷에
열리지 않는다.

```bash
gcloud compute ssh omnime-prod-app --zone asia-northeast3-a --tunnel-through-iap
gcloud compute start-iap-tunnel omnime-prod-db 5432 --zone asia-northeast3-a --local-host-port=localhost:5432
```

bastion VM을 두면 이 기능과 겹치면서 패치할 기계가 하나 늘고, 외부 IP를 가진 SSH 진입점이 새로 생긴다.

### 리전이 서울인 이유

앱이 화면마다 서버를 부르므로 왕복 지연이 체감에 그대로 남는다. `us-central1`을 쓸 유일한 이유였던
무료 티어가 사라진 이상, 태평양을 건널 이유가 없다.

### 이미지 저장소가 Artifact Registry인 이유

**기계에 레지스트리 비밀번호를 심지 않기 위해서다.** VM의 서비스 계정이 곧 자격이고 권한은 IAM으로
준다. 같은 리전에 두면 이미지를 당겨 오는 길이 구글 망 안에서 끝나 이그레스도 없다. Docker Hub는
private 저장소를 쓸 수는 있지만 토큰을 VM에 두어야 하고, 다른 대륙에서 당겨 오며, 무료 등급의 pull
제한을 받는다.

## 적용 순서

```bash
# 1. state 버킷. 딱 한 번, 로컬 state로.
terraform -chdir=terraform/bootstrap init
terraform -chdir=terraform/bootstrap apply -var project_id=<PROJECT>

# 2. VPC·방화벽·이미지 저장소
terraform -chdir=terraform/envs/shared init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/shared apply -var project_id=<PROJECT>

# 3. 인스턴스
terraform -chdir=terraform/envs/prod init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/prod apply -var project_id=<PROJECT>
```

`shared`가 먼저다. `prod`는 서브넷과 이미지 저장소를 **이름으로** 찾으므로 없으면 apply가 실패한다.

## 지켜야 할 것

- **비밀값을 tfvars에 넣지 않는다.** state에 평문으로 남는다. Secret Manager에 넣고 이름만 참조한다.
- **데이터 디스크에 `prevent_destroy`가 걸려 있다.** 지우려면 코드를 먼저 고쳐야 한다 —
  실수로 `destroy`가 DB를 가져가는 일을 막는 유일한 장치다.
- **예산 알림을 첫날 건다.** 크레딧은 자동으로 멈추지 않고 90일 뒤 그냥 청구로 넘어간다.
- **dev는 쓰지 않을 때 멈춘다.** 멈춘 VM은 디스크값만 낸다.
- 사양을 바꾸는 것은 `envs/prod/main.tf`의 `instances` 표 한 줄이다. `allow_stopping_for_update`가
  켜져 있어 재부팅으로 끝난다.

## 비용

VM 4대 + 디스크 80GB + 외부 주소 4개로 **대략 월 $60~70**을 예상한다. 정확한 값은 리전·환율·실제
사용량에 따라 달라지므로 **가격 계산기로 확인하고 예산 알림을 걸어 실제 청구로 검증한다.** 크레딧
$300은 90일까지다.

줄일 곳을 미리 적어 둔다.
- `app`과 `db`를 e2-micro로 내리면 VM 값의 절반이 빠지지만, 임베딩 모델과 pgvector 인덱스가
  1GB 안에서 도는지 확인해야 한다.
- 외부 주소 4개 중 셋은 바깥으로 나가는 길로만 쓴다. Cloud NAT로 묶을 수 있지만 게이트웨이 하나가
  주소 넷보다 비싸서 이 규모에서는 손해다.

## 남은 TODO

- **HTTPS 인증서.** 도메인이 아직 없다. 생기면 `edge_ip` 출력값으로 A 레코드를 걸고 nginx VM에서
  certbot으로 받는다. 인증서는 `/srv/letsencrypt`(데이터 디스크)에 두어 VM을 갈아끼워도 남게 한다.
- `envs/shared` — Secret Manager 껍데기
- 앱 배포 경로 (Terraform이 하지 않는다)
- `startup.sh`의 역할별 컨테이너 기동
