output "front_name" {
  value = module.front.container_name
}

output "demo_name" {
  value = module.demo.container_name
}

output "front_url" {
  value = "http://localhost:8081"
}

output "demo_url" {
  value = "http://localhost:8083"
}