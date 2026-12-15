# Event-driven Notification System

A small distributed system in which services communicate **asynchronously over RabbitMQ**:
when a user signs up, the user-service publishes a `user.created` event, and the
notification-service reacts to it, without either service knowing the other exists.

Built with plain Java 21, RabbitMQ and Docker Compose. No frameworks.

## Architecture

```mermaid
graph LR
    C["Client (curl / Invoke-RestMethod)"] -- "HTTP POST /signup" --> U["user-service
    :8080
    publishes events"]
    U -- "user.created (AMQP)" --> B["RabbitMQ
    exchange 'events' (direct)
    queue 'notifications' (durable)"]
    B -- "push (event-driven)" --> N["notification-service
    consumes + manual ack"]
```

Three containers on one Compose network:

| Service                | Role                                                                                                                                     | Inbound ports           |
| ---------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- | ----------------------- |
| `user-service`         | HTTP endpoint `POST /signup`; wraps the request into a `user.created` event and publishes it to the `events` exchange                    | 8080                    |
| `notification-service` | Declares the durable `notifications` queue, binds it to `events` with routing key `user.created`, consumes events, acknowledges manually | -                       |
| `rabbitmq`             | Broker: stores and routes events; management UI included                                                                                 | 5672 (AMQP), 15672 (UI) |

Producer and consumer are fully decoupled: neither knows the other's address,
and they can be started, stopped and rebuilt independently.

## What the system demonstrates

1. **Event-driven communication.** The consumer never polls. It registers a callback
   and the broker pushes events when they exist. The same pattern powers the HTTP
   endpoint: the publish runs in a request handler, not in a polling loop.
2. **Decoupling through a broker.** Stopping the notification-service does not
   affect signups. The broker stores events until the consumer returns.
3. **Reliable delivery (at-least-once) via manual acknowledgements.** A message is
   only deleted from the queue after the consumer confirms it was processed
   (`basicAck`). If the consumer dies mid-processing, the broker returns the
   message to the queue and redelivers it later.
4. **Failure and recovery.** Kill the consumer, keep signing up, restart it:
   no event is lost (demo below).
5. **A distributed-systems pitfall solved properly.** Services starting before the
   broker is ready get `Connection refused` (a startup race). The Compose healthcheck
   therefore tests the exact capability the services depend on - an open TCP
   connection to port 5672 - and `depends_on: condition: service_healthy` starts
   the services only after the broker genuinely accepts AMQP connections.
   `restart: on-failure` adds self-healing as a second layer.

## How to run

Requirements: Docker (Docker Desktop).

```bash
docker compose up --build
```

Wait until the log shows:

```
Container ...rabbitmq-1 Healthy
user-service-1 | User service listening on http://localhost:8080/signup
notification-service-1 | Waiting for notifications
```

Then trigger a user action:

```bash
curl -X POST http://localhost:8080/signup \
  -d '{"userId":1,"email":"sara@example.com"}'
```

(PowerShell: `Invoke-RestMethod -Method Post -Uri http://localhost:8080/signup -Body '{"userId":1,"email":"sara@example.com"}'`)

Expected log output, one command later:

```
user-service-1         | Published: {"type":"user.created","userId":1,"email":"sara@example.com"}
notification-service-1| Notification: {"type":"user.created","userId":1,"email":"sara@example.com"}
notification-service-1| Acked tag: 1
```

RabbitMQ management UI: http://localhost:15672 (guest / guest).

## Demo: failure and recovery

```bash
docker compose stop notification-service
curl -X POST http://localhost:8080/signup -d '{"userId":2,"email":"omar@example.com"}'
docker compose start notification-service
docker compose logs --tail 10 notification-service
```

The signup still returns HTTP 201 (the producer never notices the consumer is gone),
and when notification-service comes back it immediately receives and acknowledges
the event that was stored meanwhile. The broker's storage outlives the consumer.

![Failure and recovery: consumer stopped, event published while dead, consumer restarted, event delivered and acked](screenshots/failure-recovery-log.png)

The broker's own metrics confirm it: one message queued while the consumer was down, then drained and acknowledged when it returned.

![RabbitMQ overview: queued message draining and consumer ack spike](screenshots/failure-recovery-graph.png)

## Repo structure

```
compose.yaml                 one command starts the whole system
user-service/                producer: HTTP endpoint + event publishing
  Dockerfile                 multi-stage build (Maven build, slim JRE runtime)
  pom.xml
  src/main/java/app/UserServiceApplication.java
notification-service/        consumer: queue declaration + event handling
  Dockerfile
  pom.xml
  src/main/java/app/NotificationServiceApplication.java
```

## Implementation notes

- **Configuration via environment.** Services read `RABBITMQ_HOST` from the
  environment (default `localhost`), so the same code runs locally and in Compose.
- **Idempotent declarations.** Both services declare their exchanges/queues on every
  start, so the system bootstraps itself against a fresh broker.
- **Durable queue, pinned versions.** The queue survives a broker restart; base
  images are pinned (`rabbitmq:3.13-management`, `eclipse-temurin:21-jre`), no `latest`.
- **Known trade-off.** The event JSON is assembled by merging the request body
  into the event string; a production version would parse and rebuild it with a
  JSON library.

Author: Mohamed Youssef
