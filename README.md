# Retriova

Retriova is a visual API failure and recovery lab. It reproduces a lost response after a successful write, retries the request, and shows the evidence behind the outcome. Use the built-in checkout to learn the behavior or connect an approved application to test over real HTTP.

**Live demo** · Vercel deployment pending account authorization and hosting approval. See the [Vercel deployment guide](docs/VERCEL_DEPLOYMENT_GUIDE.md).

## Stack and architecture

React and Vite power the browser workspace. Nginx serves the UI and proxies REST calls to the Java 21 Spring Boot API. MySQL with Flyway stores demo orders, profiles, runs and visitor sessions. MongoDB stores request timelines. A second Spring Boot service and independent MySQL database verify connected requests over private HTTP. Docker Compose brings up all six services. Verification uses JUnit, Vitest and Playwright.

| Directory | Responsibility |
| --- | --- |
| `frontend/` | React workspace, Nginx gateway and browser tests |
| `backend/` | Lab API, integration runner, public-demo controls and Flyway migrations |
| `sample-target-app/` | Independent sample API and scoped order verification |
| `railway/` | Hosting service deployment settings |
| `docs/` | Architecture, API, testing, learning and deployment documentation |

## Start on Windows

Install Docker Desktop, enable the WSL 2 engine, and start Docker Desktop. On a laptop with at least 4 logical CPUs and 8 GB of RAM, reserve about 4–6 GB for Docker/WSL and keep 8 GB of free disk space for images, builds and data. These are development estimates. You do not need local MySQL, MongoDB, Java or Node.js to run the Compose application.

From PowerShell or a WSL terminal in the repository root:

```powershell
docker compose up --build -d --wait
docker compose ps
```

Open [Retriova](http://localhost:8080). The web UI binds to localhost. Retriova’s API, its database services and the reference backend use the Compose network.

| Task | Command |
| --- | --- |
| Inspect services | `docker compose ps -a` |
| Follow relevant logs | `docker compose logs -f --tail=120 api sample-target web` |
| Check database startup | `docker compose logs --tail=100 mysql mongo target-db` |
| Start after reopening Docker Desktop | `docker compose up -d --wait` |
| Rebuild after source changes | `docker compose up --build -d --wait` |
| Stop and preserve data | `docker compose down` |

If port 8080 is in use, change the host side of the web port mapping in `compose.yaml`. If startup reports an unhealthy service, check `docker compose ps -a` and read that service’s logs, then rerun the start command after correcting the problem. The two MySQL databases and MongoDB use persistent volumes. The in-app reset deletes only the selected workspace’s demonstration records, profiles and traces, including that workspace’s reference orders.

## Demo walkthrough

1. Open **Integration Hub → Connect sample application**. Retriova registers the independent reference target, probes its product endpoint and prepares two editable profiles.
2. Go to **Recovery Comparison**, select **Connected application** and choose **Retry after failure**.
3. In the unsafe profile, two requests create two distinct orders. In the protected profile, the retry returns the first order ID and the verification endpoint finds a single order.
4. Select **Inspect evidence** to see actual status codes, durations, record IDs and the event timeline.
5. Select **Built-in demo** to reproduce a comparable failure entirely in Retriova, or use **Sample Checkout** to receive an actual post-commit HTTP 504 and retry it from the browser.

![Configured reference integration with two saved profiles](docs/screenshots/integration.jpg)

![Connected comparison with two verified unsafe records and one verified protected record](docs/screenshots/comparison.jpg)

## What the results establish

Retriova separates execution success from record verification. A connected run against the example proves the stored count through a scoped, read-only verification endpoint. Approved apps without that contract report HTTP evidence and an Unverified or Inconclusive outcome. The connected runner models the loss after observing an actual target response. The trace labels simulated loss separately from the target’s actual HTTP status.

Retriova currently supports the reference service and one operator-approved local app. It ships as a single-instance lab with scoped demo isolation, exact outbound allowlists, capped request and response sizes, deadlines, throttling, and redirect blocking.

Public demo mode uses signed, isolated 24-hour visitor sessions, quotas and cleanup across all three databases. It exposes only the preapproved reference target. The local Compose setup retains the operator-approved local application workflow. A unique MySQL constraint and payload check allow a protected request to replay the original order even when requests overlap.

## Documentation

- [Architecture and data model](docs/ARCHITECTURE.md)
- [Integration setup and security rules](docs/INTEGRATION_GUIDE.md)
- [REST API reference](docs/API_REFERENCE.md)
- [Testing and development commands](docs/TESTING.md)
- [Learning guide](docs/LEARNING_GUIDE.md)
- [Interview guide](docs/INTERVIEW_GUIDE.md)
- [Build checklist](docs/BUILD_PLAN.md)

- [Vercel deployment guide](docs/VERCEL_DEPLOYMENT_GUIDE.md)
- [Railway deployment guide](docs/DEPLOYMENT_GUIDE.md)
- [Production checklist](docs/PRODUCTION_CHECKLIST.md)

Suggested GitHub topics · `java`, `spring-boot`, `react`, `mysql`, `mongodb`, `docker`, `full-stack`, `rest-api`, `api-testing`, `idempotency`.
