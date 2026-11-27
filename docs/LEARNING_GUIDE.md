# Learning guide

1. Start both applications and use the built-in demo from the landing page. Follow the browser’s network tab while submitting a checkout. Look at `api.js`, `Checkout`, and `LabController`.
2. Enable the simulated timeout and repeat. Trace the first order through `OrderService`, `DemoOrder` and the unique index in `V1__lab.sql`. See where the order commit ends before the checkout reports 504.
3. Run concurrent duplicates. Read `SimulationEngine` and `LabIntegrationTest`. Explain why an in-memory check followed by an insert can race and why MySQL gets the final say.
4. Connect the reference service. Read `sample-target-app/OrderApi`, `TargetOrderService`, the JPA repository and its migration. Compare the approved verification response with the persisted connected result.
5. Read `IntegrationController`, `IntegrationService` and `ApprovedTargets`. Follow the saved profile from `integrations.jsx` through validation, approval and MySQL persistence.
6. Read `ConnectedRunner` and `TargetHttp`. Follow a protected run in the browser while locating the exact delay, simulated loss, retry, independent verification and digest comparison in Java.
7. Inspect the two stores. `ConnectedRunRepository` owns paginated queries and aggregate counts. `TraceRepository` owns event documents. Open the dashboard and the timeline for the same experiment and see why they use different evidence.
8. Read the tests in `backend/src/test`, `frontend/src`, and `frontend/scripts/e2e.mjs`. Reproduce one failure yourself, then change a test expectation to understand how a regression would be caught.

A useful exercise is to retry the same reference key with a different quantity. Predict the HTTP result, check the verification endpoint and identify the constraint that ensures the original order stays intact.
