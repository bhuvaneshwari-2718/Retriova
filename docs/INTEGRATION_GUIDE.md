# Integration guide

## Reference walkthrough

1. Open the Integration Hub and select **Connect sample application**. This registers the Compose service, saves unsafe and protected order profiles, and runs the connection check.
2. Open **Saved test profiles**. Edit the cart JSON, such as `{"sku":"ORBIT","quantity":2}`. Products are SIGNAL, ORBIT and RELAY. Quantity must be 1–20. Use the same cart in both profiles when comparing processing modes.
3. Choose **Retry after failure** and run **Unsafe order demo**. The run shows two HTTP 201 responses and two target order IDs.
4. Repeat with **Protected order**. The first response is 201, and the retry returns HTTP 200 with the same ID. The approved verification endpoint reads exactly one order.
5. Inspect the timing and event sequence in **Request Timeline**. Open **Recovery Comparison → Connected application** to run both explicitly saved profiles side by side.

## Bring an authorized local application

Run the target backend outside Docker with a JSON health endpoint and a test-only GET or POST endpoint. On Windows and macOS with Docker Desktop, configure the following in the repository’s untracked `.env` file. Replace the example port and paths with your approved values.

```dotenv
RETRIOVA_LOCAL_ORIGIN=http://host.docker.internal:9000
RETRIOVA_LOCAL_PROBE=/health
RETRIOVA_LOCAL_ENDPOINT=/test/orders
RETRIOVA_LOCAL_METHOD=POST
```

Restart with `docker compose up -d --wait api web`. If the target is running in WSL, make sure Docker Desktop can reach the chosen service through the Windows host. Use a port and bind address accessible to Docker Desktop, and keep the backend on a private test network. If running Retriova directly on the host instead of Compose, use `http://localhost:9000` for the approved origin.

Open **Add application**, select **Approved local app**, enter a name and description, then test the connection. Save the endpoint profile with a JSON object and optionally select the target’s supported idempotency header. The optional `X-Test-Label` field is for synthetic labels. Use test data in request bodies.

Without an approved verification contract, the lab reports HTTP observations and Unverified or Inconclusive. A trustworthy future verification adapter would need a read-only endpoint scoped to one run, returning unique persisted record IDs correlated with the attempted requests. This release implements that contract for the bundled reference app. This release supports operator-approved local testing with fixed destinations.

## Outbound boundaries

- The operator configures a single local origin and exact probe and execution paths. Browser input selects a configured target. Registry changes do not silently retarget saved integrations. HTTPS uses the normal JVM trust configuration.
- Only GET and POST are allowed in profiles. Retriova generates idempotency keys and forwards only the supported test label. The internal reference reset has a fixed route and is never a user-configurable method or path.
- Redirects and proxy use are disabled. Two operations may be active per server process. A global token bucket starts with 20 operations and replenishes one operation every three seconds. A run sends at most two attempts and one verification request. HTTP bodies have a four-second deadline, and request and response payload caps are 4 KiB and 32 KiB respectively.
- Browser-facing services are bound to loopback in Compose. Reference verification and reset are available only on its internal Docker network by default. Use demo credentials only for the sample services. Profiles accept the generated idempotency header and optional synthetic test label.
