variable "name" {
  type = string
}

variable "region" {
  type = string
}

variable "subnets" {
  type = map(string)
}

# IAP 터널로 열어 둘 포트. SSH 말고 DB·Redis가 함께 있는 이유는 bastion을 두지 않기 때문이다 —
# 운영자가 DB에 붙는 길이 이것뿐이다. 인터넷에서는 여전히 닿지 않는다.
variable "iap_ports" {
  type    = list(string)
  default = ["22", "5432", "6379"]
}

# 역할에서 역할로 나는 길. 여기 없는 조합은 닿지 않는다.
variable "role_paths" {
  type = map(object({
    from = string
    to   = string
    port = number
  }))
  default = {}
}

# dev에 닿을 수 있는 주소. 집·사무실 IP를 넣는다. 비워 두면 규칙 자체를 만들지 않는다.
variable "dev_allowed_cidrs" {
  type    = list(string)
  default = []
}

# 서버를 옮기는 동안만 켠다(deploy/MIGRATION.md). 켜면 nginx에 UDP 51821이 열린다.
variable "migration_tunnel" {
  type    = bool
  default = false
}
