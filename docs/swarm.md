# flota-service en Docker Swarm

El stack (`docker-stack.yml`) despliega MySQL y flota-service con varias réplicas. Los scripts para manejarlo están en `swarm/`.

```
                    internet :8083
                          |
          +---------------+----------------+
          |     routing mesh de Swarm      |
          +-------+----------------+-------+
                  |                |
   EC2 flota-service (manager)   EC2 flota-service-worker (worker)
   +-----------------------+     +-----------------------+
   | flota-service réplica |     | flota-service réplica |
   | mysql (volumen)       |     |                       |
   +-----------+-----------+     +-----------+-----------+
               |       red overlay "backend"  |
               +------------------------------+
```

## Scripts

| Script | Dónde | Qué hace |
|---|---|---|
| `swarm/init-manager.sh [ip-privada]` | manager | Inicia el Swarm y marca el nodo de la base (`rl.db=true`). Si ya existe, no hace nada |
| `swarm/unir-worker.sh <token> <ip-manager>` | worker | Une el nodo como **worker** |
| `swarm/crear-secrets.sh` | manager | Crea `db_password`, `jwt_secret` e `internal_api_key` si no existen |
| `swarm/desplegar-stack.sh` | manager | Crea los secretos, despliega el stack y espera a que las réplicas estén sanas; falla si Swarm hace rollback |
| `swarm/escalar.sh <n>` | manager | Cambia la cantidad de réplicas y muestra en qué nodo quedó cada una |
| `swarm/estado.sh` | manager | Nodos, servicios y réplicas |
| `deploy/aws-recursos.sh` | pipeline | Crea ECR, abre los puertos del Swarm y asigna el rol `LabInstanceProfile` |

## Paso a paso

### 1. Nodo manager

En la EC2 `flota-service` (con Docker instalado; `deploy/preparar-ec2.sh` lo instala):

```bash
bash swarm/init-manager.sh
```

### 2. Añadir un nodo worker

Crear otra EC2 llamada `flota-service-worker` **en el mismo security group**. En el manager:

```bash
docker swarm join-token -q worker        # imprime el token
```

En el worker:

```bash
bash swarm/unir-worker.sh <token> <ip-privada-del-manager>
```

Para sumar otro **manager**: `docker swarm join-token -q manager` y el mismo comando de unión con ese token. Verificar con `docker node ls`.

### 3. Puertos

`deploy/aws-recursos.sh` abre entre los nodos del mismo security group: 2377/tcp (administración), 7946/tcp y udp (descubrimiento) y 4789/udp (overlay). El 22 y el 8083 se abren a mano.

### 4. Desplegar

```bash
set -a; . ./.env; set +a
FLOTA_IMAGE=<cuenta>.dkr.ecr.us-east-1.amazonaws.com/flota-service:latest bash swarm/desplegar-stack.sh
bash swarm/estado.sh
```

### 5. Escalar

```bash
bash swarm/escalar.sh 4     # sube a 4 réplicas
bash swarm/escalar.sh 2     # baja a 2
curl http://<ip>:8083/actuator/health
```

Las réplicas nuevas entran al balanceo cuando pasa su healthcheck, así que el servicio sigue respondiendo mientras se escala. Si se suma un worker con el stack ya corriendo, Swarm no mueve las réplicas existentes; para repartirlas: `docker service update --force flota_flota-service`.

### 6. Probar en local (un solo nodo)

```bash
docker build -t flota-service:local .
docker swarm init
bash swarm/init-manager.sh
FLOTA_IMAGE=flota-service:local bash swarm/desplegar-stack.sh
```

Para salir: `docker stack rm flota` y `docker swarm leave --force`.

## Decisiones técnicas

**Escalabilidad.** flota-service no guarda sesiones: el JWT lleva el usuario y el rol, por lo que cualquier réplica atiende cualquier petición y se puede subir o bajar `replicas` sin cambios. El routing mesh publica el 8083 en todos los nodos y reparte entre réplicas sanas, sin balanceador aparte.

**Disponibilidad.** 2 réplicas repartidas en dos nodos: si una cae o se está actualizando, la otra atiende. `order: start-first` levanta la réplica nueva y espera su healthcheck antes de bajar la antigua; con `failure_action: rollback`, una versión que no arranca vuelve sola a la anterior y `desplegar-stack.sh` hace fallar el pipeline.

**Mantenibilidad.** Cada versión queda en ECR con el hash del commit, así se sabe qué corre y se puede volver atrás. Todo el cluster se crea y actualiza con scripts idempotentes, sin pasos manuales. Las claves van como secretos de Swarm (archivos en `/run/secrets` leídos con `SPRING_CONFIG_IMPORT=optional:configtree:/run/secrets/`), no como variables de entorno.

**MySQL con una réplica fija en el manager.** Una base no se escala subiendo `replicas`: cada copia tendría datos distintos. Se fija al nodo con el volumen (`rl.db=true`) y usa `endpoint_mode: dnsrr`. No publica puertos: solo se alcanza desde la red overlay.

**Límites de recursos.** 768 MB y 1 CPU por réplica (reserva de 384 MB) para que una réplica descontrolada no afecte a las demás y Swarm no sobrecargue un nodo.

## Mejoras pendientes

- Un solo manager: lo recomendado son 3 para tolerar la pérdida de uno.
- MySQL es punto único de falla; lo ideal sería Amazon RDS Multi-AZ.
- Las tablas las crea Hibernate (`ddl-auto=update`); con varias réplicas conviene Flyway.
- El login a ECR dura 12 horas; pasado ese tiempo, un nodo sin la imagen no podría bajarla hasta el siguiente deploy.
