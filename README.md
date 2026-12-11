# Retriova

**Visual API failure and recovery testing platform**

Retriova demonstrates what happens when a client retries after a server commits an order and the response goes missing. It runs the same retry against unsafe and idempotent Java APIs, then shows the HTTP receipts, persisted order IDs, and request timeline.

[27-second demo recording](docs/demo/retriova-demo.mp4) · [Five-minute walkthrough](docs/DEMO_WALKTHROUGH.md) · [Architecture](docs/ARCHITECTURE.md) · [Testing](docs/TESTING.md) · [Run locally](#run-locally)

**Project status** · Implemented as a local Java full-stack portfolio project. Browse the recorded evidence on GitHub or start the complete application with Docker Compose.

## The reliability problem

After an order commits, the client can still time out before it sees the response. If the client retries and the server treats the request as new, the customer can end up with two orders. An idempotent API uses a stable key to identify the same logical operation and return the original result.

## The evidence

Retriova sends both attempts over real HTTP to **Reference Orders**, an independently running Spring Boot service with its own MySQL database. It then calls a scoped, read-only verification endpoint and compares the persisted order IDs with the HTTP receipt IDs.

| Connected retry | Actual responses | Verified outcome |
| --- | --- | --- |
| Unsafe | `201` → `201` | Two persisted orders with distinct IDs |
| Protected | `201` → `200` | One persisted order. Both receipts identify the original order. |

[![Connected recovery comparison showing two unsafe orders and one protected order with their HTTP receipts](docs/screenshots/recovery-comparison.jpg)](docs/screenshots/recovery-comparison.jpg)

The **connected runner** observes the target’s actual response, then models response loss from the client’s perspective before retrying. The timeline records the actual response and the simulated loss as separate events. The **built-in simulation lab** runs entirely inside Retriova. Its separate **Sample Checkout** can return a real HTTP `504` to the browser after committing an order, then recover the original order when the browser retries.

## Application preview

<table>
  <tr>
    <th>Dashboard</th>
    <th>Integration Hub</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/dashboard.jpg"><img src="docs/screenshots/dashboard.jpg" width="450" alt="Retriova dashboard populated with recorded built-in and connected runs"></a></td>
    <td><a href="docs/screenshots/integration-hub.jpg"><img src="docs/screenshots/integration-hub.jpg" width="450" alt="Integration Hub listing the connected Reference Orders application"></a></td>
  </tr>
  <tr>
    <th>Request Timeline</th>
    <th>Experiment Details</th>
  </tr>
  <tr>
    <td><a href="docs/screenshots/request-timeline.jpg"><img src="docs/screenshots/request-timeline.jpg" width="450" alt="Connected request timeline showing modeled loss, retry, and verification"></a></td>
    <td><a href="docs/screenshots/experiment-details.jpg"><img src="docs/screenshots/experiment-details.jpg" width="450" alt="Protected experiment details showing the same receipt ID and one observed record"></a></td>
  </tr>
</table>

[Full desktop and mobile screenshot gallery](docs/DEMO_WALKTHROUGH.md#screenshot-gallery)

## How Retriova works

1. Start the six-service Docker Compose stack and open the local UI.
2. In **Integration Hub**, choose **Connect sample application**. Retriova probes the reference service and saves the unsafe and protected order profiles.
3. In **Recovery Comparison**, select **Connected application → Retry after failure** and run both profiles.
4. Open **Inspect evidence** for observed statuses, durations, and order IDs. Follow **Open request timeline** for the ordered events.
5. Use **Experiment History** and **Dashboard** to find saved runs or switch to the built-in lab to test success, delays, lost responses, duplicates, and retries.

## Architecture

```mermaid
flowchart LR
    Browser["Browser · React and Vite"] --> Gateway["Nginx · UI and /api proxy"]
    Gateway --> Lab["Retriova · Spring Boot REST API"]
    Lab --> LabSQL[("MySQL · orders, integrations and run summaries")]
    Lab --> Trace[("MongoDB · request timelines")]
    Lab -->|"Bounded HTTP and scoped verification"| Target["Reference Orders · independent Spring Boot API"]
    Target --> TargetSQL[("Separate MySQL · reference orders")]
```

| Area | Stack |
| --- | --- |
| Frontend | React, React Router, Vite and CSS |
| Backend | Java 21, Spring Boot, Spring MVC, Maven, Spring Data JPA and JdbcTemplate |
| Data | MySQL 8.4, Flyway migrations and Spring Data MongoDB |
| Testing | JUnit 5, Spring Boot integration tests, Vitest, Testing Library and Playwright |
| DevOps | Docker, Docker Compose and Nginx |

### Technical highlights

- **REST and layered Java services.** Controllers validate workspace-scoped requests. Services handle simulation, idempotency and verification. Repositories persist orders, profiles and runs.
- **Transactional idempotency.** The reference service scopes its unique key to workspace, run, mode and idempotency key. A conflicting insert resolves to the committed row. Reusing a key with a different cart returns `409 Conflict`.
- **Concurrency and real evidence.** The duplicate scenario issues concurrent requests. The protected path lets MySQL arbitrate races. The connected verification endpoint reads stored IDs from the target database.
- **Trace storage.** MySQL holds operational records and run summaries. MongoDB holds ordered request events. The UI distinguishes execution status from verification and identifies unavailable traces or unknown record counts.
- **Bounded integrations.** Target selection is operator-approved and subject to exact route checks, request and response caps, deadlines, throttling and redirect rejection.

## Testing evidence

**Fresh portfolio run:** 16 JUnit tests and 8 Vitest tests passed, the Vite production build succeeded, and Chromium exercised the six-service Compose stack. The connected results, MongoDB timelines, and reference orders survived a full-stack restart. See the [verification record](docs/TESTING.md#portfolio-verification) for the current portfolio run and the earlier implementation checks.

## Run locally

Install Docker Desktop on Windows, enable the WSL 2 engine, and start Docker Desktop. The application containers include the runtimes and databases.

```powershell
git clone https://github.com/bhuvaneshwari-2718/Retriova.git
Set-Location Retriova
docker compose up --build -d --wait
docker compose ps
```

Open [http://localhost:8080](http://localhost:8080) on the machine running Docker. The web port binds to loopback and the APIs and databases communicate over the Compose network.

| Task | Command |
| --- | --- |
| Inspect startup | `docker compose ps -a` |
| View application logs | `docker compose logs --tail=100 api sample-target web` |
| Stop and retain the database volumes | `docker compose down` |

If port 8080 is occupied, change the host side of the web port in `compose.yaml`. See the [test instructions](docs/TESTING.md) for JUnit, Vitest and Playwright commands.

## Project structure

```text
Retriova/
├── frontend/           React UI, Nginx config and Playwright workflow
├── backend/            Lab REST API, integrations, Flyway and tests
├── sample-target-app/  Independent order service and verification endpoint
├── docs/               Guides and screenshots
├── compose.yaml        Standard six-service local stack
└── compose.dev.yaml    Database port mappings for development tests
```

## Scope and documentation

Retriova is a single-instance lab for authorized local testing. The bundled target supplies its own verification contract. Other approved local applications can produce real HTTP observations with outcomes marked **Unverified** or **Inconclusive** when stored records cannot be verified. Workspace isolation is designed for the local demo.

- [Five-minute demo and screenshot gallery](docs/DEMO_WALKTHROUGH.md)
- [Architecture and data model](docs/ARCHITECTURE.md)
- [Integration Hub and outbound restrictions](docs/INTEGRATION_GUIDE.md)
- [REST API reference](docs/API_REFERENCE.md)
- [Testing and development](docs/TESTING.md)
- [Learning guide](docs/LEARNING_GUIDE.md)
- [Interview guide](docs/INTERVIEW_GUIDE.md)
- [Implementation checklist](docs/BUILD_PLAN.md)
