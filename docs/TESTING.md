# Testing

## Run locally

Run the full stack for browser tests. Use Node.js 24 in a separate PowerShell terminal.

```powershell
docker compose up --build -d --wait
npm --prefix frontend ci
npm --prefix frontend test
npm --prefix frontend run build
Push-Location frontend
npx playwright install chromium
npm run test:e2e
Pop-Location
docker compose restart api sample-target web
docker compose up -d --wait
Push-Location frontend
npm run test:e2e -- --resume
Pop-Location
```

The browser test uses a new workspace and saves screenshots, its local browser storage and the run paths in ignored `frontend/.e2e/`. The resume step reopens that workspace after service restart and checks the saved history, SQL result and Mongo timelines. If 8080 is unavailable or you use a system Chromium, set `RETRIOVA_URL` or `RETRIOVA_CHROMIUM` before running the script. Keep the test artifact directory local because it contains the workspace capability.

### JUnit against the databases

Use Java 21 and Maven 3.9+. Stop the full stack before opening the development database ports. Start the three databases with the development override and launch the independent target in its own terminal. Stop any existing process bound to port 8081 before starting it.

```powershell
docker compose -f compose.yaml -f compose.dev.yaml up -d --wait mysql mongo target-db
mvn -f sample-target-app/pom.xml spring-boot:run
```

Run the Retriova tests from another terminal in the repository root. Maven starts Retriova on temporary ports.

```powershell
$env:RETRIOVA_TEST_SAMPLE = 'true'
mvn -f backend/pom.xml test
```

With Bash, use `RETRIOVA_TEST_SAMPLE=true mvn -f backend/pom.xml test`. Omitting the flag skips the live reference integration class while retaining the built-in and outbound safety tests. To develop with Vite, start Retriova with `mvn -f backend/pom.xml spring-boot:run` and use `npm --prefix frontend run dev` in a separate terminal.

## Checks recorded for this upgrade

- JUnit ran 16 tests with zero failures. The original 10 exercised built-in checkout and scenarios against MySQL and MongoDB. The connected tests exercised the real HTTP sample, every protected scenario, unsafe retries and duplicates, scoped reset, idempotency conflict, exact target and route validation, ordinary target outcomes and persisted evidence. Safety tests checked redirect blocking, a 32 KiB response cap, a stalled response deadline, concurrency and rate limits.
- Vitest ran 8 tests with zero failures. They covered built-in checkout replay and dashboard retry, both comparisons, integration registration and connection recovery, JSON validation, opening an events trace and filtering connected history.
- The React production build succeeded. Chromium automation exercised all main screens, used keyboard navigation at 390 pixels, checked the reset dialog, and asserted the actual reference run results.
- All six Compose services were stopped and brought back with their existing volumes. The same browser workspace recovered both connected results and MongoDB timelines. Direct checks after restart confirmed two unsafe rows and one protected row in reference MySQL. Ten routes also passed a horizontal overflow check at 390 pixels.
- The cloud Docker build sandbox could not resolve dependency registries. Equivalent Docker build stages used previously downloaded dependencies for the workspace run. The checked-in Dockerfiles use the standard online builds for Docker Desktop.
