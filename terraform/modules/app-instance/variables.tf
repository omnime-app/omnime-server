variable "name" { type = string }
variable "zone" { type = string }
variable "subnet_id" { type = string }
variable "tags" { type = list(string) }

variable "machine_type" {
  type    = string
  default = "e2-small"
}

# 무료 티어 30GB는 계정 전체 합산이다. dev와 prod가 나눠 써야 둘 다 공짜로 들어간다.
variable "boot_disk_gb" {
  type    = number
  default = 10
}

variable "data_disk_gb" {
  type    = number
  default = 10
}

variable "image" {
  type    = string
  default = "ubuntu-os-cloud/ubuntu-2404-lts-amd64"
}

variable "deletion_protection" {
  type    = bool
  default = false
}
