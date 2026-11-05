# prod는 역할마다 VM 한 대다. 한 대에 다 얹는 것보다 비싸지만, 무엇이 무엇에 닿는지를 방화벽으로
# 적을 수 있고 하나가 메모리를 먹어도 나머지가 함께 죽지 않는다.
#
#   인터넷 ──▶ nginx ──▶ app ──┬──▶ db
#                              └──▶ redis
#
# 운영자는 이 그림에 없다. IAP 터널로 각 VM에 바로 붙는다 — bastion을 두지 않은 이유이고, IAP는
# 외부 IP가 없는 VM에 붙는 것이 원래 용도라 아래 구성과 잘 맞는다.
#
# **바깥에서 보이는 것은 nginx 하나다.** 나머지 셋은 외부 주소가 아예 없고, 나가는 길은 Cloud NAT가
# 준다. 인바운드를 방화벽이 막는 것과 주소가 없는 것은 다르다 — 앞은 규칙 한 줄에 달려 있고,
# 뒤는 규칙을 잘못 고쳐도 노출될 주소 자체가 없다.

data "google_compute_subnetwork" "prod" {
  name   = "omnime-prod"
  region = var.region
}

locals {
  # **전부 가장 작은 사양으로 시작한다.** 실제로 무엇이 모자란지는 띄워 보기 전에는 알 수 없고,
  # 못 버티면 이 표의 한 줄을 고쳐 apply하면 재부팅으로 끝난다 — allow_stopping_for_update가 켜져 있다.
  #
  # **e2-micro는 1GB에 기본 0.25 vCPU다.** nginx·redis·db에는 이 사용자 수에서 넉넉하다.
  #
  # **app만 e2-medium(4GB, 1 vCPU)이다**(2026-11-01 e2-small에서 올림 — 아래 app 칸). 임베딩 모델을 켜는 데 드는 상주 메모리를 실측했더니
  # 베이스라인 대비 +813MB였고 그중 ~627MB가 힙 밖이다. 1GB로는 스프링 본체와 함께 설 자리가
  # 없어서, 상주 사용량이 램을 넘고 스왑이 완충이 아니라 상시 통로가 된다 — JVM은 GC가 힙 전체를
  # 훑어서 그 통로를 가장 나쁘게 쓴다.
  #
  # 여기 적혀 있던 "ONNX ~300m"은 실측의 3분의 1이었다. 토크나이저 하나가 ONNX 세션보다 더
  # 든다(+459MB vs +333MB)는 것을 그때는 몰랐다.
  instances = {
    # TLS 종단과 리버스 프록시. 램을 거의 쓰지 않는다. 인증서(/etc/letsencrypt)를 VM보다 오래 남기려고
    # 데이터 디스크를 붙인다 — VM을 갈아끼울 때마다 다시 발급하면 Let's Encrypt의 주당 발급 한도에 걸린다.
    nginx = {
      machine_type = "e2-micro"
      data_disk_gb = 10
      address      = "static"
      protected    = true
      swap_gb      = 2
    }

    # Spring + ONNX 임베딩 모델. 실측 상주 사용량은 스프링 본체에 임베딩 +813MB가 얹혀 ~1.2GB다.
    # 2GB면 여유가 있으리라 봤으나 실측으로는 스왑을 늘 쓴다(아래 swap_gb).
    #
    # **로그와 임베딩 모델 때문에 디스크를 붙인다.** 로그는 logback이 앱 400MB·에러 200MB를 상한으로
    # 굴리고, 모델은 135MB다(model.onnx 118MB + tokenizer.json 17MB). 10GB는 pd-standard의 하한이라
    # 둘을 합쳐도 남는다.
    #
    # **모델을 여기 두는 것이 로그를 여기 두는 것보다 중요하다.** 컨테이너 쓰기 레이어에 받으면
    # 배포마다 이미지가 바뀌며 컨테이너가 recreate되고, 그때마다 135MB를 HuggingFace에서 다시
    # 받는다 — 첫 요청이 15초 넘게 걸리던 원인이다. 재시작은 캐시를 지키지만 배포는 지우지 못한다.
    #
    # **용량이 아니라 격리가 이유다.** 부트 디스크 20GB에는 /var/lib/docker가 함께 있다. 로그를
    # 거기 두면 넘치는 로그가 docker pull과 apt까지 멈춰 세워 기계 전체를 흔들고, 반대로 쌓인
    # 이미지가 디스크를 채우면 로그가 함께 멎는다. 상한을 믿는 것과 물리적으로 갈라 두는 것은
    # 다르다.
    #
    # 인스턴스를 갈아끼울 때 남는 것은 부수적인 이득이다. **사양 변경은 여기 해당하지 않는다** —
    # allow_stopping_for_update가 제자리에서 처리하므로 부트 디스크는 그대로 살아 있다. OS
    # 이미지를 바꾸거나 VM을 다시 만들 때가 그렇다.
    # **2026-11-01 e2-small → e2-medium.** 2GB에서는 스왑이 상시 통로가 되어 GC가 앱을 통째로 멈췄다 —
    # gc.log에 Pause Remark 26.96초(User 0.77s·Sys 1.15s·Real 26.96s, 나머지는 스왑 읽기 대기), Young 7.3초·1.4초.
    # 힙은 330MB 중 105MB만 썼고 swappiness는 이미 10이었다 — 설정이 아니라 램이 모자랐다. 월 약 +$15.7.
    app = {
      machine_type = "e2-medium"
      data_disk_gb = 10
      address      = "none"
      protected    = false
      # 상주 사용량이 램 안에 들어와 스왑이 완충이 되리라 봤지만, **실측으로는 늘 쓴다**(2026-10-23, 자바
      # 1.2GB 중 455MB가 스왑). 4GB는 첫 모델 로드의 순간 스파이크까지 받아 내는 몫이다. 줄이는 일은 힙 상한과
      # 토크나이저 쪽에서 한다(terraform/README.md).
      # 힙 상한은 e2-medium에 맞춰 2026-11-06에 512MB → 1GB(Dockerfile JAVA_OPTS). 1.5GB 이상은 모델 첫 로드 몫이 줄어 두지 않는다.
      swap_gb = 4
    }

    # Postgres. shared_buffers를 작게 잡아도 pgvector 인덱스를 만들 때 한 번씩 크게 든다.
    db = {
      machine_type = "e2-micro"
      data_disk_gb = 30
      address      = "none"
      protected    = true
      # Postgres는 스왑을 타면 질의 지연이 통째로 흔들린다. 여유는 두되 기대지 않는다.
      swap_gb = 2
    }

    # Redis. maxmemory 64mb에 AOF뿐이라 가장 가볍다. 디스크가 필요한 이유는 재시작에 리프레시 토큰이
    # 전부 사라지지 않게 AOF를 켜 두기 때문이다.
    redis = {
      machine_type = "e2-micro"
      data_disk_gb = 10
      address      = "none"
      protected    = true
      swap_gb      = 2
    }
  }
}

module "instance" {
  source   = "../../modules/instance"
  for_each = local.instances

  name      = "omnime-prod-${each.key}"
  role      = each.key
  zone      = var.zone
  region    = var.region
  subnet_id = data.google_compute_subnetwork.prod.id

  machine_type       = each.value.machine_type
  swap_gb            = each.value.swap_gb
  data_disk_gb       = each.value.data_disk_gb
  external_address   = each.value.address
  startup_script     = file("${path.module}/../../scripts/startup.sh")
  dockerhub_username = var.dockerhub_username

  deletion_protection = each.value.protected
}

# 기계가 스스로 할 수 있어야 하는 것만 준다. 배포도 비밀값 읽기도 여기 없다 —
# 그것은 배포 경로가 자기 자격으로 한다.
resource "google_project_iam_member" "instance" {
  for_each = {
    for pair in setproduct(keys(local.instances), [
      # ops agent가 로그와 지표를 보낸다. 없으면 Cloud Logging이 조용히 비어 있다.
      "roles/logging.logWriter",
      "roles/monitoring.metricWriter",
    ]) : "${pair[0]}-${basename(pair[1])}" => { role_name = pair[0], iam_role = pair[1] }
  }

  project = var.project_id
  role    = each.value.iam_role
  member  = "serviceAccount:${module.instance[each.value.role_name].service_account_email}"
}

# 비밀값을 읽는 권한. **시크릿 하나 단위로 준다** — 프로젝트 전체에 accessor를 주면 앞으로 만드는
# 모든 비밀값이 네 대의 기계에 함께 열린다.
#
# 무엇을 읽는지는 역할이 정한다. **db가 AI 키를 읽을 이유가 없고, app이 DB의 관리자 비밀번호를 만들
# 이유가 없다.** 기동 스크립트가 잘못 불러도 여기서 막힌다.
locals {
  secret_readers = merge(
    # 이미지를 당겨 오는 것은 넷 다 해야 한다.
    { for role in keys(local.instances) : "${role}-dockerhub" => { role = role, secret = "dockerhub-token" } },
    {
      "app-secrets" = { role = "app", secret = "omnime-app-secrets" }
      "app-apns"    = { role = "app", secret = "omnime-apns-key" }
      "app-db-pass" = { role = "app", secret = "omnime-db-password" }
      "db-password" = { role = "db", secret = "omnime-db-password" }
      # 백업이 R2에 올릴 자격. **이 줄이 없어서 백업이 한 번도 돌지 않았다** — 시크릿은 만들어져
      # 있었지만 db VM이 읽지 못해 `/srv/backup.env`가 생기지 않았고, 기동 스크립트는 그것을
      # `non-fatal`로 넘겼다(2026-09-04 로그).
      "db-backup" = { role = "db", secret = "omnime-backup-r2" }
    }
  )
}

resource "google_secret_manager_secret_iam_member" "readers" {
  for_each = local.secret_readers

  project   = var.project_id
  secret_id = each.value.secret
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${module.instance[each.value.role].service_account_email}"
}

variable "zone" {
  type    = string
  default = "asia-northeast3-a"
}

# Docker Hub 계정 이름. 비워 두면 기동 스크립트가 로그인을 건너뛴다 — public 이미지만 쓰는 동안에는
# 자격이 필요 없다.
variable "dockerhub_username" {
  type    = string
  default = ""
}

# DNS가 가리킬 주소. omnime.p-e.kr과 api.omnime.p-e.kr의 A 레코드가 둘 다 이 값을 가리킨다.
output "edge_ip" { value = module.instance["nginx"].external_ip }

output "internal_ips" {
  value = { for role, instance in module.instance : role => instance.internal_ip }
}
