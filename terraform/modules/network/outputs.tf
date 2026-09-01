output "network_name" {
  value = google_compute_network.this.name
}

output "subnet_ids" {
  value = { for key, subnet in google_compute_subnetwork.this : key => subnet.id }
}
