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

# 예약 주소를 붙일지. DNS가 가리키는 역할에만 켠다.
variable "static_ip" {
  type    = bool
  default = false
}

variable "image" {
  type    = string
  default = "ubuntu-os-cloud/ubuntu-2404-lts-amd64"
}

variable "deletion_protection" {
  type    = bool
  default = false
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
