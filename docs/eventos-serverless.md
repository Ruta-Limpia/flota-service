# Cola SQS, Lambda y API Gateway

Cuando un camión pasa a **MANTENCION** o **FUERA_SERVICIO**, el administrador recibe un correo. Así puede reasignar las rutas que tenía ese camión a otro disponible antes de que se note en terreno.

Para hacerlo usamos una cola SQS, una función Lambda y SNS para el correo. Además, un API Gateway delante de flota-service para que se use por HTTPS y con límite de peticiones. Todo se crea con Serverless Framework: el archivo es `lambda-alertas/serverless.yml` y lo despliega el pipeline en cada push a `main`.

## Cómo funciona

```
cliente ──HTTPS──> API Gateway ──> flota-service (Swarm, 2 réplicas) ──> MySQL
                                        │
                                        │ PATCH /camiones/{id}/estado
                                        v
                                   cola SQS ──(si falla 3 veces)──> DLQ
                                        │
                                        v
                                 Lambda "alertas"
                                        │ MANTENCION / FUERA_SERVICIO
                                        v
                                   SNS ──> correo
```

1. El administrador cambia el estado de un camión. flota-service lo guarda en MySQL y, **después de confirmar la transacción**, manda un mensaje a la cola. Si el estado no cambió (se pide el mismo que ya tenía), no manda nada.
2. La cola guarda los mensajes hasta que la Lambda los lee (**productor**: flota-service, **consumidor**: la Lambda).
3. La Lambda revisa cada mensaje. Si el camión quedó en `MANTENCION` o `FUERA_SERVICIO`, publica en SNS. Los demás cambios (por ejemplo `DISPONIBLE` a `EN_RUTA`) solo quedan en el log de CloudWatch.
4. SNS manda el correo a quien esté suscrito.

Un mensaje se ve así (no lleva claves ni tokens):

```json
{
  "id": "6b0f0c8e-5d0e-4a8f-9a57-3c1f1f0c2a11",
  "tipo": "CAMION_NO_DISPONIBLE",
  "camionId": 1,
  "patente": "RLAB12",
  "modelo": "Hyundai HD78",
  "conductorId": 2,
  "estadoAnterior": "DISPONIBLE",
  "estadoNuevo": "MANTENCION",
  "fecha": "2026-11-28T15:00:00Z"
}
```

## Dónde está cada cosa

- `src/main/java/.../evento/`: el evento y la clase que lo manda a SQS (`SqsPublicadorEventos`)
- `src/main/java/.../config/EventosConfig.java`: si no hay cola configurada (local, tests, Compose), los eventos no se mandan
- `CamionServiceImpl.cambiarEstado`: ahí se publica el evento
- `lambda-alertas/`: la Lambda (es otro proyecto Maven, aparte, en Java sin Spring)
- `lambda-alertas/serverless.yml`: la cola, la DLQ, la Lambda, SNS y el API Gateway
- `pruebas/e2e.sh`: la prueba de punta a punta

## Decisiones que tomamos

**¿Por qué una cola y no llamar directo a la Lambda?** Para que el cambio de estado no dependa de las alertas. flota-service guarda y responde de inmediato. Si la Lambda o el correo fallan, el camión igual queda con su nuevo estado y los mensajes esperan en la cola.

**Si SQS falla, el servicio no se cae.** El mensaje se manda en un hilo virtual aparte. Si SQS no responde, queda el error en el log y el administrador recibe su respuesta igual (hay un test para esto).

**El mensaje sale después de guardar en la base.** Usamos `@TransactionalEventListener`, así no se avisa de un cambio que después se deshizo.

**Reintentos y DLQ.** Si a la Lambda le falla un mensaje (por ejemplo, SNS no responde), le avisa a SQS cuál falló y solo ese se reintenta (`ReportBatchItemFailures`). Si falla 3 veces, va a la DLQ, donde queda 14 días. Un mensaje que no es JSON se descarta, porque reintentarlo no lo arregla.

**Una Lambda sin Spring.** La función es chica, así que usamos Java puro: el jar pesa unos 11 MB y arranca más rápido que subir Spring Boot a Lambda.

**Sin llaves de AWS en el código.** La EC2 usa el rol `LabInstanceProfile` para escribir en SQS y la Lambda usa `LabRole`. En AWS Academy no se pueden crear roles, así que usamos los del laboratorio.

**API Gateway.** Lo pusimos por tres cosas:
- La API queda con HTTPS sin configurar certificados.
- Limita a 20 peticiones por segundo (ráfagas de 50), lo que protege el backend de abusos.
- Solo publica `/api/v1/camiones/**` y `/actuator/health`. `/api/v1/internal/**` es solo para los otros microservicios, así que no la publicamos: desde el API Gateway responde 404. Esas llamadas entre servicios van directo a la IP del servicio, con la clave `X-Internal-Key`.

El JWT lo valida flota-service, no el API Gateway: el gateway solo deja pasar las rutas permitidas y limita el tráfico.

## Variables del repositorio

| Nombre | Tipo | Para qué |
|---|---|---|
| `ALERTA_EMAIL` | variable | correo que recibe las alertas. AWS manda un correo para confirmar la suscripción y hay que aceptarlo una vez |
| `AUTH_API_URL` | variable (opcional) | URL de auth-service, para que la prueba e2e pueda iniciar sesión como admin |
| `JWT_SECRET` | secret | debe ser **el mismo en los 4 servicios**, si no flota-service rechaza los tokens de auth-service |

## Pruebas

- `SqsPublicadorEventosTest`: el JSON que llega a SQS y que un error de SQS no rompa nada
- `EventoFlotaTest`: el tipo del evento según el estado nuevo del camión
- `CamionServiceImplEventosTest`: pasar a MANTENCION publica un evento de alerta, pasar a EN_RUTA publica solo el cambio, y repetir el mismo estado no publica nada
- `AlertasHandlerTest` (Lambda): avisa con MANTENCION y FUERA_SERVICIO, no avisa con otros cambios, descarta mensajes inválidos y, si SNS falla, solo ese mensaje vuelve a la cola
- `pruebas/e2e.sh`: corre contra el API Gateway. Revisa HTTPS, health, que la ruta interna no esté, el 401 sin token; con la URL de auth inicia sesión como admin, crea un camión, lo pasa a MANTENCION, espera en CloudWatch la alerta de la Lambda y borra el camión de prueba

```bash
bash pruebas/e2e.sh https://<id>.execute-api.us-east-1.amazonaws.com https://<url-de-auth>
```

La URL del API Gateway sale en el pipeline, en el job de Serverless, paso "Mostrar las salidas".
