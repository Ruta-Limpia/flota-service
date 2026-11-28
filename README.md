# flota-service

Microservicio de **flota de camiones** de Ruta Limpia (Spring Boot 4, Java 25, MySQL). Administra los camiones, su estado (`DISPONIBLE`, `EN_RUTA`, `MANTENCION`, `FUERA_SERVICIO`) y los tipos de residuo que cada uno puede recoger. Corre en el puerto **8083**.

Los tokens JWT los emite [auth-service](https://github.com/Ruta-Limpia/auth-service); este servicio solo los valida (mismo `JWT_SECRET` en los 4 servicios).

## Evento: camión fuera de servicio

Al pasar un camión a `MANTENCION` o `FUERA_SERVICIO`, flota-service manda un mensaje a una cola SQS; una Lambda lo lee y avisa al administrador por correo (SNS). Un API Gateway protege la entrada. Todo está en [docs/eventos-serverless.md](docs/eventos-serverless.md).

## Endpoints

| Método | Ruta | Rol |
|---|---|---|
| POST | `/api/v1/camiones` | ADMIN |
| GET | `/api/v1/camiones?estado=` | ADMIN |
| GET | `/api/v1/camiones/{id}` | ADMIN |
| PUT | `/api/v1/camiones/{id}` | ADMIN |
| PATCH | `/api/v1/camiones/{id}/estado` | ADMIN |
| DELETE | `/api/v1/camiones/{id}` | ADMIN |
| GET | `/api/v1/camiones/mi-camion` | CONDUCTOR |
| GET | `/api/v1/internal/camiones/disponibles?tipoResiduo=` | otros servicios (header `X-Internal-Key`) |
| GET | `/actuator/health` | público |
| GET | `/swagger-ui.html` | público |

## Variables de entorno

| Variable | Por defecto | Para qué |
|---|---|---|
| `DB_URL` | MySQL local `rl_flota` en el 3308 | conexión a la base |
| `DB_USER` / `DB_PASSWORD` | `root` / `root` | credenciales |
| `JWT_SECRET` | secreto de desarrollo | firma de los JWT (igual en los 4 servicios) |
| `INTERNAL_API_KEY` | `rl-internal-dev` | clave de `/api/v1/internal/**` |
| `EVENTOS_COLA_URL` | vacía | URL de la cola SQS; vacía = no se envían eventos (local y tests) |
| `SEED_DATA` | `always` | `always` carga los camiones de `data.sql`; `never` no los carga |
| `SWAGGER_ENABLED` | `true` | activa Swagger |

## Probar en local con Docker

```bash
docker compose up -d --build        # flota-service + MySQL
curl http://localhost:8083/actuator/health
curl -i http://localhost:8083/api/v1/camiones          # 401 sin token
docker compose down -v
```

O con `bash deploy/desplegar.sh`, que además espera a que el servicio responda.

## Dockerfile

Imagen de **dos etapas**: la primera compila con Maven y separa el jar en capas; la final solo lleva el JRE de Alpine y esas capas. Buenas prácticas aplicadas:

- Las dependencias se descargan antes de copiar el código, así quedan en caché mientras no cambie el `pom.xml`.
- `.dockerignore` deja entrar solo lo necesario al build.
- Corre con un usuario sin privilegios (`spring`), no como root.
- `HEALTHCHECK` contra `/actuator/health`, que usa Swarm para saber cuándo una réplica está lista.

## Docker Swarm

`docker-stack.yml` define MySQL + flota-service (2 réplicas) con secretos, red overlay, actualización sin caída y rollback automático. Cómo iniciar el cluster, sumar nodos manager y worker, desplegar y escalar está en **[docs/swarm.md](docs/swarm.md)**.

## Pipeline CI/CD

`.github/workflows/ci-cd.yml`:

| Etapa | Cuándo | Qué hace |
|---|---|---|
| Build y tests | push y PR a `main`/`develop` | `./mvnw verify` con H2 (servicio y Lambda); guarda los reportes y los jar |
| Imagen Docker | igual | construye la imagen, la levanta con MySQL, prueba `/actuator/health` y un 401 sin token, y revisa que no corra como root |
| Publicar en ECR | solo `main` | `deploy/aws-recursos.sh` crea ECR, reglas del security group y rol de las EC2 si faltan; sube la imagen con el hash del commit |
| Cola, Lambda y API Gateway | solo `main` | Serverless Framework crea la cola SQS (+ DLQ), la Lambda de alertas, el tema SNS y el API Gateway (ver [docs/eventos-serverless.md](docs/eventos-serverless.md)) |
| Deploy en Swarm | solo `main` | conecta a las EC2 con EC2 Instance Connect, inicia el Swarm, suma el worker, despliega el stack y verifica desde internet |
| Prueba e2e | solo `main` | `pruebas/e2e.sh` recorre API Gateway → flota-service → SQS → Lambda → SNS |

### Secrets y variables del repositorio

| Nombre | Tipo | Para qué |
|---|---|---|
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN` | secrets | credenciales temporales de AWS Academy (se renuevan en cada sesión del Learner Lab) |
| `JWT_SECRET` | secret | **el mismo en los 4 servicios**; si no existe, se genera uno distinto en cada EC2 y los tokens de auth no sirven |
| `ALERTA_EMAIL` | variable | correo que recibe las alertas de camiones fuera de servicio |
| `AUTH_API_URL` | variable (opcional) | URL de auth-service, para el flujo con token de la prueba e2e |
| `EC2_INSTANCE_NAME`, `EC2_WORKER_NAME` | variables (opcionales) | nombres de las EC2; por defecto `flota-service` y `flota-service-worker` |
| `SEED_DATA` | variable (opcional) | `never` por defecto en producción |

Hay que crear el environment `produccion` de GitHub (Settings > Environments) y tener una EC2 con Docker llamada `flota-service` y el puerto 8083 abierto en su security group.

## Tests

`./mvnw verify` corre 27 pruebas sobre H2: validación de JWT, la API completa (roles, 401/403/404, creación, cambio de estado, borrado y endpoint interno) y los eventos hacia SQS. La Lambda tiene sus propias 6 pruebas (`./mvnw -f lambda-alertas/pom.xml verify`).

## Despliegue en AWS (Learner Lab)

| Qué | Valor |
|---|---|
| Cluster Docker Swarm | 2 nodos: manager `flota-service` (Elastic IP `18.210.159.237`) y worker `flota-service-worker` |
| Servicio (routing mesh) | `http://18.210.159.237:8083` y `http://3.93.38.171:8083` |
| API Gateway (HTTPS) | `https://lkyp5jtnw1.execute-api.us-east-1.amazonaws.com` |
| Cola SQS | `rl-flota-eventos-prod` (DLQ: `rl-flota-eventos-dlq-prod`) |
| Lambda | `rl-flota-eventos-prod-alertas` |
