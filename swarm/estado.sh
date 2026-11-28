#!/usr/bin/env bash
# Muestra el estado del cluster y del stack.
set -euo pipefail

echo "== Nodos"
docker node ls
echo
echo "== Servicios del stack"
docker stack services flota
echo
echo "== Replicas de flota-service"
docker service ps flota_flota-service --filter desired-state=running \
    --format 'table {{.Name}}\t{{.Node}}\t{{.CurrentState}}'
