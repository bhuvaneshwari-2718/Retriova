# API reference

Send a lowercase UUID in `X-Lab-Workspace` for browser workspace routes. JSON writes use `Content-Type: application/json`. Errors use Spring problem details where available. Use this API on the local development stack.

## Existing built-in routes

| Method and path | Purpose |
| --- | --- |
| `GET /api/products` | Sample catalog, workspace optional |
| `POST /api/orders` | Create or replay a checkout order with `Idempotency-Key`. Optional `simulateTimeout=true` returns 504 after creation |
| `POST /api/experiments` | Run a built-in experiment with `sku`, `quantity`, `scenario` and `mode` |
| `GET /api/experiments` | Latest 100 built-in experiments |
| `GET /api/experiments/{id}` | Built-in evidence and order rows |
| `GET /api/experiments/{id}/timeline` | Built-in event timeline |
| `GET /api/requests` | Latest 100 built-in traces |
| `GET /api/dashboard` | Built-in totals |
| `DELETE /api/demo` | Reset the calling workspace, returning 204 |

## Connected routes

| Method and path | Success | Purpose |
| --- | --- | --- |
| `GET /api/integration-targets` | 200 | Available administrator-approved origins, methods and paths |
| `GET /api/integrations` | 200 | Active applications, up to 100 |
| `POST /api/integrations` | 201 | Register an exact approved origin |
| `PUT /api/integrations/sample` | 200 | Connect or prepare the sample with both profiles |
| `GET /api/integrations/{id}` | 200 | Application configuration and last connection result |
| `PUT /api/integrations/{id}` | 200 | Edit name and description |
| `DELETE /api/integrations/{id}` | 204 | Archive application and retain prior runs |
| `POST /api/integrations/{id}/connection` | 200 | Run the approved probe and return its classified state |
| `GET /api/integrations/{id}/profiles` | 200 | List active profiles |
| `POST /api/integrations/{id}/profiles` | 201 | Create a profile |
| `PUT /api/integrations/{id}/profiles/{profile}` | 200 | Update a profile |
| `DELETE /api/integrations/{id}/profiles/{profile}` | 204 | Archive a profile |
| `POST /api/integrations/{id}/profiles/{profile}/runs` | 201 | Execute a scenario synchronously and store the evidence |
| `GET /api/connected-runs` | 200 | History with optional `integration`, `limit` (1–100) and `offset` |
| `GET /api/connected-runs/{id}` | 200 | Structured run evidence |
| `GET /api/connected-runs/{id}/timeline` | 200 | Saved MongoDB events |
| `GET /api/connected-overview` | 200 | Connected totals and combined scenario counts |

### Example profile and run

The following object is a valid reference profile request body.

```json
{
  "name": "Protected order",
  "method": "POST",
  "path": "/demo/orders/protected",
  "requestJson": "{\"sku\":\"ORBIT\",\"quantity\":2}",
  "testLabel": "checkout demo",
  "keyHeader": "Idempotency-Key"
}
```

On Windows PowerShell, use `Invoke-RestMethod` to connect, list profiles and run the retry.

```powershell
$api = 'http://localhost:8080/api'
$headers = @{ 'X-Lab-Workspace' = [guid]::NewGuid().ToString() }
$app = Invoke-RestMethod "$api/integrations/sample" -Method Put -Headers $headers
$root = "$api/integrations/$($app.id)"
Invoke-RestMethod "$root/connection" -Method Post -Headers $headers
$profile = Invoke-RestMethod "$root/profiles" -Headers $headers |
  Where-Object { $_.path -eq '/demo/orders/protected' }
$run = Invoke-RestMethod "$root/profiles/$($profile.id)/runs" -Method Post -Headers $headers `
  -ContentType 'application/json' -Body '{"scenario":"RETRY"}'
Invoke-RestMethod "$api/connected-runs/$($run.id)/timeline" -Headers $headers
```

A successful protected retry has `execution: PASSED`, `verification: VERIFIED`, `attempts: 2`, `expectedRecords: 1`, `verifiedRecords: 1`, and `prevented: 1`. The response evidence includes the actual HTTP status, duration, byte length, SHA-256 digest and observed order ID for each attempt. For ordinary targets, unknown record counts are JSON null. The scenario enum is NORMAL, SLOW, RESPONSE_LOST, DUPLICATE or RETRY. SLOW needs the bundled reference contract. Failed experiments can still receive 201 when the result resource was recorded successfully.

Invalid inputs are 400, nonexistent workspace resources are 404, key reuse with a changed cart is 409 on the order API, and exceeded outbound limits are 429. Result storage failures after target activity are 503. A missing Mongo timeline returns 404 with the SQL result still available.

## Reference API on the internal network

Use `X-Retriova-Workspace` and `X-Retriova-Run` UUIDs for scoped reads and writes.

| Method and path | Purpose |
| --- | --- |
| `GET /demo/products` | Product SKUs and readiness probe |
| `POST /demo/orders/{unsafe\|protected}` | Validated demo cart with `Idempotency-Key`. Optional bounded `X-Retriova-Delay-Ms` |
| `GET /demo/orders/id/{id}` | One order in the supplied workspace/run |
| `GET /demo/verification/{unsafe\|protected}` | Reads stored order IDs for the run and mode |
| `DELETE /demo/workspace` | Deletes records for the supplied workspace |
