---
applyTo: "{src/main/java/**/config/WebSocket*.java,src/main/java/**/controller/**/*WebSocket*.java,src/main/java/**/*Event*.java,src/main/java/**/*Listener*.java,src/main/resources/templates/**/*.html,src/main/resources/static/**/*.js}"
---

# 50 - WebSocket / Real-time Rule

## 1. Current source status

The supplied source has the WebSocket starter dependency, an empty `WebSocketConfig`, and a `WebSocketController` whose sample STOMP code is commented out. This is scaffolding, not a verified real-time feature. Re-check source and runtime before claiming otherwise.

## 2. Define the event before wiring

For every real-time feature, specify:
- Business event: e.g. order status changed or public stock display changed.
- Event producer and exact point in business flow.
- Intended recipients and authorization rule.
- Payload fields; send minimum necessary information.
- Delivery semantics: best-effort notification or durable event requiring replay.
- Reconnect/resync behavior.

Do not use WebSocket for ordinary request/response CRUD where REST is simpler.

## 3. STOMP design

If using Spring STOMP, explicitly define and document:
- Endpoint and allowed origins.
- Application destination prefix.
- Broker/topic/user destination prefixes.
- Authentication handshake/principal propagation.
- Subscription authorization.
- Message size/rate limits and heartbeat policy where appropriate.

Never allow arbitrary client input to broadcast trusted stock/order state. Client must not be able to publish authoritative inventory updates.

## 4. Security

- Reuse the project's actual Spring Security session/authentication model unless migration is explicitly requested.
- Authenticate the WebSocket handshake and authorize destinations/subscriptions.
- A user may subscribe only to data they are permitted to see.
- Do not broadcast private order details on a global topic.
- Validate Origin/CORS policy; do not use wildcard origins with credentials.
- Treat all inbound messages as untrusted and validate payload/size/rate.
- Avoid exposing user identifiers or internal fields unnecessarily.

## 5. Transaction ordering and event correctness

- Publish business notifications only after the corresponding DB transaction commits.
- Prefer `@TransactionalEventListener(phase = AFTER_COMMIT)` for simple in-process notification when appropriate.
- Understand that AFTER_COMMIT listener is not durable: process crash after commit can lose notification.
- Use Transactional Outbox only if reliable delivery/recovery is a real requirement; do not add complexity without scope.
- Do not send success notifications before DB commit.
- Make client updates idempotent and able to resync authoritative state through REST after reconnect.

## 6. Client lifecycle

- Connect only when needed; disconnect/cleanup on page exit.
- Handle reconnect with bounded backoff; avoid reconnect loops.
- Handle duplicate messages and stale/out-of-order updates using event ID/version/timestamp when needed.
- WebSocket message is a notification/update signal, not the sole durable source of truth.
- Do not show a successful purchase merely because a socket message arrived.

## 7. Verification

Test authenticated and unauthenticated connections, allowed/blocked subscriptions, user A vs user B isolation, transaction rollback (no success event), reconnect, duplicate delivery and malformed payload. Verify with integration tests or an explicit manual test record.
