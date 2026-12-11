# Retriova in five minutes

The walkthrough follows one order retry through the UI, two Java services, and two MySQL outcomes. The screenshots came from one running local Compose instance. The gallery also includes the built-in lab, a recovered checkout, and the connected history.

[Watch the 27-second browser recording](demo/retriova-demo.mp4). The recording uses a separate connected run, so its order IDs differ from the gallery.

## 0:00–0:45 · Connect the reference service

From the landing page, click **Connect an application**. In **Integration Hub**, click **Connect sample application**. Retriova probes the independent Spring Boot reference service and creates the **Unsafe order demo** and **Protected order** profiles. Look for the **Connected** badge and the two saved routes.

[![Reference Orders connected with both saved profiles](screenshots/sample-application-connected.jpg)](screenshots/sample-application-connected.jpg)

## 0:45–2:15 · Run both retry policies

Go to **Recovery Comparison → Connected application**. Select **Reference Orders**, the unsafe and protected profiles, and **Retry after failure**. Click **Run connected comparison**.

| Side | What happens | What to inspect |
| --- | --- | --- |
| Unsafe | The first request returns `201` and Retriova models a lost client response. The retry returns another `201`. | The reference verification endpoint returns two distinct stored IDs. |
| Protected | The first request returns `201`. Retriova retries the same logical request with the same idempotency key. The target returns `200` with the original receipt ID. | Both receipts match the single persisted ID returned by verification. |

In the captured comparison, the unsafe receipts identify orders **10** and **12**. Both protected receipts identify order **9**. Order IDs are generated for each run.

The reference database enforces a unique idempotency key within the run and processing mode. In unsafe mode the reference service deliberately omits that key when inserting. In protected mode a key conflict resolves to the row already committed for that request.

[![Actual connected retry comparison with verified record IDs and HTTP statuses](screenshots/recovery-comparison.jpg)](screenshots/recovery-comparison.jpg)

## 2:15–3:45 · Inspect the persisted evidence

On the protected result, click **Inspect evidence**, then **Open request timeline**. Find the first `201`, the modeled loss, the retry, the actual `200`, and the verification event. The loss event uses a modeled `504`; the target’s actual HTTP receipts are recorded independently. The details screenshot masks the generated retry key.

[![MongoDB-backed timeline showing the observed HTTP response, simulated loss, retry and verification](screenshots/request-timeline.jpg)](screenshots/request-timeline.jpg)

Open **Experiment History**, select **Connected application**, and filter by **Reference Orders**. The two saved runs remain available for inspection. The dashboard summarizes recorded activity across built-in and connected runs.

## 3:45–5:00 · Compare with the built-in lab

**Simulation Lab** and the **Built-in demo** comparison exercise the Retriova API’s own orders. For an actual HTTP failure visible in the browser, open **Sample Checkout**, enable **Simulate a timeout after commit**, and click **Place simulated order**. The checkout endpoint returns HTTP `504` after the commit. Click **Retry same request** and look for **Recovered original order**.

[![Sample Checkout after recovering the original order from an actual HTTP 504](screenshots/sample-checkout.jpg)](screenshots/sample-checkout.jpg)

## Screenshot gallery

| Desktop screen | Evidence |
| --- | --- |
| [Landing page](screenshots/landing.jpg) | Entry points for the built-in lab and Integration Hub |
| [Dashboard](screenshots/dashboard.jpg) | Real experiment totals, verification metrics and recent runs |
| [Integration Hub](screenshots/integration-hub.jpg) | The registered reference app and the connection workflow |
| [Connected sample](screenshots/sample-application-connected.jpg) | Approved app status and unsafe/protected profiles |
| [Simulation Lab](screenshots/simulation-lab.jpg) | Built-in scenario, configuration and completed run result |
| [Sample Checkout](screenshots/sample-checkout.jpg) | Original order recovered after the browser retries |
| [Recovery Comparison](screenshots/recovery-comparison.jpg) | Actual HTTP responses and checked order IDs on both sides |
| [Request Timeline](screenshots/request-timeline.jpg) | Connected attempts, modeled loss, retry and verification events |
| [Experiment History](screenshots/experiment-history.jpg) | Saved connected experiments filtered by reference app |
| [Experiment Details](screenshots/experiment-details.jpg) | Protected result and matching receipt IDs |

| Mobile, 390 px viewport | Evidence |
| --- | --- |
| [Dashboard](screenshots/mobile-dashboard.jpg) | Responsive overview cards |
| [Recovery Comparison](screenshots/mobile-recovery-comparison.jpg) | Stacked unsafe and protected results |
| [Request Timeline](screenshots/mobile-request-timeline.jpg) | Ordered request and verification events |
