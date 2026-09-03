variable "name" { type = string }
variable "zone" { type = string }
variable "region" { type = string }
variable "subnet_id" { type = string }

# 방화벽이 길을 낼 때 쓰는 이름. nginx | app | db | redis | dev
variable "role" { type = string }

# 역할 말고 더 붙일 태그. 환경 구분처럼 여러 역할이 함께 갖는 것을 넣는다.
variable "extra_tags" {
  type    = list(string)
  default = []
}

variable "machine_type" {
  type    = string
  default = "e2-small"
}

# OS만 두면 10GB로도 남지만, 여기에 도커 이미지가 함께 산다. 부트 jar 하나가 194MB이고 그 안의
# onnxruntime만 93MB라, 이전 판을 몇 개 들고 있는 것만으로 금세 찬다. 디스크가 차면 배포가 아니라
# 그 위에서 도는 것이 먼저 멈춘다.
variable "boot_disk_gb" {
  type    = number
  default = 20
}

# 0이면 데이터 디스크를 만들지 않는다. 상태를 들지 않는 역할이 그렇다.
variable "data_disk_gb" {
  type    = number
  default = 0
}

# pd-standard가 가장 싸다. balanced나 SSD는 이 워크로드가 요구하지 않는다 — 병목은 디스크가 아니라
# 외부 AI 호출이다.
variable "disk_type" {
  type    = string
  default = "pd-standard"
}

# 외부 주소를 어떻게 둘지. `none` | `ephemeral` | `static`.
#
# **불리언 두 개로 나누지 않는다.** "주소가 있는가"와 "고정인가"를 따로 두면 고정인데 주소가 없는
# 조합이 만들어지고, 그것은 apply할 때까지 드러나지 않는다.
#
# 기본이 `none`인 이유는, 주소를 붙이는 것이 결정이어야 하기 때문이다. 인바운드를 방화벽이 막고
# 있더라도 주소가 있는 기계는 방화벽 한 줄만 잘못 고치면 인터넷에 노출된다. 주소가 없으면 그 실수가
# 노출로 이어지지 않는다.
variable "external_address" {
  type    = string
  default = "none"

  validation {
    condition     = contains(["none", "ephemeral", "static"], var.external_address)
    error_message = "external_address must be one of: none, ephemeral, static."
  }
}

variable "image" {
  type    = string
  default = "ubuntu-os-cloud/ubuntu-2404-lts-amd64"
}

variable "deletion_protection" {
  type    = bool
  default = false
}

# 스왑 크기(GB). **스왑은 순간을 받으라고 두는 것이지 상시 부족을 메우는 것이 아니다** — JVM은 GC가
# 힙 전체를 훑어서 스왑으로 나간 페이지를 계속 도로 끌어온다. 그럼에도 역할마다 다르게 두는 이유는
# 지금 사양(e2-micro, 1GB)에서 app만 상주 사용량이 램을 넘기 때문이다. 정답은 램을 올리는 것이고
# 이것은 그때까지의 임시 방편이다.
variable "swap_gb" {
  type    = number
  default = 2
}

variable "startup_script" {
  type    = string
  default = ""
}

# Docker Hub 계정 이름. **토큰이 아니다** — 토큰은 Secret Manager에 있고 기동 스크립트가 그때 읽는다.
# 계정 이름은 비밀이 아니지만 메타데이터에 두는 값이라 그것만 여기로 온다.
variable "dockerhub_username" {
  type    = string
  default = ""
}
