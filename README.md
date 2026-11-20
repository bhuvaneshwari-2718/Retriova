# Retriova

Retriova is a visual API failure and recovery lab. It demonstrates the ambiguity of a lost response after a database commit. Run the same retry with and without idempotency, then inspect the committed MySQL orders and MongoDB timeline.

## Run the application

With Docker and the Docker Compose plugin installed, run this from the repository root.

```bash
docker compose up --build -d --wait
```

Open [Retriova](http://localhost:8080). Start with **Recovery Comparison** and select **Run comparison**. The unsafe run records two distinct order IDs. The protected run records one order and returns that same ID on retry. Open **Inspect results** for the MySQL rows and the request events. **Sample Checkout** also offers a simulated post-commit timeout. Enable it, place an order, and select **Retry same request**.

The stack persists demo data in Docker volumes. The in-app reset deletes only the workspace identified by the browser. To stop the stack while keeping its data, run `docker compose down`.

## Scenarios

| Scenario | Behavior |
| --- | --- |
| Normal success | Commit an order and return a receipt |
| Slow response | Commit an order and hold the response for 1.2 seconds |
| Response lost | Commit an order and model a client-visible 504 |
| Duplicate submission | Release two attempts through a concurrency barrier |
| Retry after failure | Commit an order, model a 504, and retry the same cart |

A **passed** experiment means it reproduced the configured behavior. Expected timeouts and expected unsafe duplicates are valid experimental outcomes. The Sample Checkout endpoint returns an actual HTTP 504 when its post-commit timeout is enabled. Experiment requests model the individual attempt responses and return a 201 with the saved experiment resource.

## Architecture

- React and Vite provide the landing page, analytics dashboard, lab, checkout, recovery comparison, timeline, history, and run details. Nginx serves the built frontend and proxies `/api` to Spring Boot.
- Spring MVC validates requests. Services isolate checkout processing, experiment orchestration, and failure scenarios. Spring Data JPA and Flyway manage MySQL orders and experiment results. Spring Data MongoDB stores sequenced request traces with a workspace history index.
- The database unique key covers workspace, request scope, and idempotency key. The protected request commits before the response is produced. A competing insert rolls back and reads the winning row in a fresh transaction. A replay with a different SKU or quantity returns a 409.
- Unsafe orders use a nullable request key in an experiment-only scope. Checkout always requires a key. Experiment order rows have a workspace-scoped foreign key to their run. Results count rows read from MySQL, and the dashboard aggregates stored results.
- The workspace UUID is an opaque capability stored in the browser. The stack binds to localhost for local demonstrations. The reset gate coordinates requests within the single API instance shipped by Compose. MySQL and MongoDB write independently. A failed timeline write marks the run failed while preserving the committed orders. Recovery from a process crash between stores and multi-instance workspace resets are outside the single-instance demo design.

## REST API

Send a lowercase UUID in `X-Lab-Workspace` on workspace requests. Product catalog requests can omit the header.

| Method | Path | Success | Details |
| --- | --- | --- | --- |
| GET | `/api/products` | 200 | Sample catalog |
| POST | `/api/orders` | 201 or 200 | Requires `Idempotency-Key`; body has `sku` and `quantity` |
| POST | `/api/experiments` | 201 | Body adds `scenario` and `mode`; returns a Location header |
| GET | `/api/experiments` | 200 | Latest 100 experiment results |
| GET | `/api/experiments/{id}` | 200 | Experiment result and committed order rows |
| GET | `/api/experiments/{id}/timeline` | 200 | Sequenced events with attempt and order IDs |
| GET | `/api/requests` | 200 | Latest 100 traces |
| GET | `/api/dashboard` | 200 | Workspace aggregates |
| DELETE | `/api/demo` | 204 | Reset the calling workspace |

Example protected retry experiment after starting Compose.

```bash
curl -i http://localhost:8080/api/experiments \
  -H 'X-Lab-Workspace: 8c94b851-5270-4f93-8577-29c145de7a7b' \
  -H 'Content-Type: application/json' \
  -d '{"sku":"SIGNAL","quantity":1,"scenario":"RETRY","mode":"PROTECTED"}'
```

## Develop and test

Use Java 21, Maven 3.9+, and Node.js 24. To run the API locally, start the databases with the development override, then launch Spring and Vite in separate terminals. Run these commands with the full Compose web service stopped so the API can bind to port 8080.

```bash
docker compose -f compose.yaml -f compose.dev.yaml up -d --wait mysql mongo
mvn -f backend/pom.xml spring-boot:run
```

```bash
cd frontend
npm ci
npm run dev
```

The JUnit 5 suite uses the running MySQL and MongoDB services and starts Spring Boot on an ephemeral HTTP port. It checks every scenario, committed rows and trace order IDs, actual checkout timeout and replay, key conflicts, eight concurrent submissions, validation, and scoped reset. Vitest covers the frontend’s retry payload, comparison results and dashboard error recovery.

```bash
mvn -f backend/pom.xml test
npm --prefix frontend ci
npm --prefix frontend test
npm --prefix frontend run build
```
