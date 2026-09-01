# shared가 만든 네트워크를 이름으로 찾는다. remote_state로 엮지 않는 이유는 그렇게 하면
# prod가 shared의 state 파일 위치까지 알아야 하기 때문이다.
data "google_compute_subnetwork" "dev" {
  name   = "omnime-dev"
  region = var.region
}

module "instance" {
  source = "../../modules/app-instance"

  name         = "omnime-dev"
  zone         = var.zone
  subnet_id    = data.google_compute_subnetwork.dev.id
  tags         = ["dev"]
  machine_type = var.machine_type

  # 무료 티어 30GB를 dev와 나눈다.
  boot_disk_gb = 10
  data_disk_gb = 10

  # dev는 언제든 지웠다 다시 만든다.
  deletion_protection = false
}

variable "zone" {
  type    = string
  default = "us-central1-a"
}

# 2GB로 시작한다. 못 버티면 e2-medium으로 한 줄 바꾸고 apply하면 재부팅으로 끝난다 —
# 작게 시작하는 대가가 거의 없다.
variable "machine_type" {
  type    = string
  default = "e2-small"
}

# dev는 쓰지 않을 때 멈춘다. 멈춘 VM은 디스크값만 낸다.
#   gcloud compute instances stop omnime-dev --zone us-central1-a

output "external_ip" { value = module.instance.external_ip }
