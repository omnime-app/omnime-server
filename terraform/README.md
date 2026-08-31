# Terraform — GCP

**골격이다.** 구조와 정해진 판단만 들어 있고, 앱 배포·비밀값·모니터링은 `TODO`로 남아 있다.

## 구성

VM 2대. Postgres·Redis·nginx는 VM이 아니라 각 VM 위의 컨테이너다.

```
VPC omnime
├── subnet prod (10.0.1.0/24)  →  omnime-prod  e2-small  상시
└── subnet dev  (10.0.2.0/24)  →  omnime-dev   e2-small  쓸 때만
```

원안의 bastion·nginx·monitoring·postgres·redis VM 5대를 뺐다.

- **bastion → IAP TCP forwarding.** 외부 IP 없이도 SSH가 되고 22번이 인터넷에 열리지 않는다.
- **nginx·postgres·redis → 컨테이너.** 이 트래픽에 VM을 따로 줄 이유가 없다.
- **monitoring → Cloud Monitoring 무료 티어.** 자체 Prometheus는 이 램에서 가장 비싼 손님이다.
- **로드밸런서 없음.** GCP HTTPS LB는 그 자체로 VM보다 비싸다. VM 위 nginx + Let's Encrypt로 받는다.

## 적용 순서

```bash
# 1. state 버킷. 딱 한 번, 로컬 state로.
terraform -chdir=terraform/bootstrap init
terraform -chdir=terraform/bootstrap apply -var project_id=<PROJECT>

# 2. VPC와 방화벽
terraform -chdir=terraform/envs/shared init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/shared apply

# 3. 인스턴스
terraform -chdir=terraform/envs/prod init -backend-config="bucket=<PROJECT>-tfstate"
terraform -chdir=terraform/envs/prod apply
```

접속은 IAP로 한다. 외부 IP가 있어도 22번은 열려 있지 않다.

```bash
gcloud compute ssh omnime-prod --zone us-central1-a --tunnel-through-iap
```

## 지켜야 할 것

- **디스크는 `pd-standard`, 합계 30GB 이내.** 무료 티어 경계이고 계정 전체 합산이다.
  `pd-balanced`나 SSD로 바꾸면 그 순간부터 과금된다.
- **비밀값을 tfvars에 넣지 않는다.** state에 평문으로 남는다. Secret Manager에 넣고 이름만 참조한다.
- **데이터 디스크에 `prevent_destroy`가 걸려 있다.** 지우려면 코드를 먼저 고쳐야 한다 —
  실수로 `destroy`가 DB를 가져가는 일을 막는 유일한 장치다.
- **dev는 쓰지 않을 때 멈춘다.** 멈춘 VM은 디스크값만 낸다.
- **예산 알림을 첫날 건다.** 크레딧은 자동으로 멈추지 않고 90일 뒤 그냥 청구로 넘어간다.

## 사양

`e2-small`(2GB)로 시작한다. 이 서버는 임베딩 모델을 JVM 안에 올리므로 여유가 많지 않다.

```
Spring (JVM 512m + ONNX ~300m)   ~1.0GB
Postgres (shared_buffers 128MB)   ~250MB
Redis (maxmemory 64mb)             ~80MB
nginx                              ~20MB
OS                                ~250MB
                                  ~1.6GB / 2GB
```

스왑 2GB를 잡아 첫 모델 로드의 순간 스파이크를 받아낸다. 못 버티면
`envs/prod/main.tf`의 `machine_type`을 `e2-medium`으로 바꾸고 apply하면 재부팅으로 끝난다.

## 남은 TODO

- `scripts/startup.sh` — 디스크 마운트, docker, 스왑, ops agent
- `envs/shared/main.tf` — Secret Manager 껍데기
- 앱 배포 경로 (Terraform이 하지 않는다)
- DNS. Cloudflare 무료 존을 쓰고 A 레코드를 prod 외부 IP로 건다
