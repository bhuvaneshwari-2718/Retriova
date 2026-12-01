# Architecture

Retriova runs a local React developer workspace and two independent Java 21 services. Nginx serves the React app and forwards workspace API requests to Retriova. The reference target uses its own schema, credentials, migrations and connection pool.

```mermaid
flowchart LR
    Browser --> Nginx
    Nginx --> Lab[Retriova Spring Boot API]
    Lab --> MainDB[(Retriova MySQL)]
    Lab --> Mongo[(MongoDB timelines)]
    Lab -->|Bounded HTTP| Target[Independent reference service]
    Target --> TargetDB[(Reference MySQL)]
    Lab -.->|Optional approved endpoint| Local[Developer's local backend]
```

## Execution paths

The built-in lab uses `LabController`, `LabService` and `SimulationEngine`. Each simulated order uses `OrderService` and the existing MySQL unique constraint. The standalone checkout can return a real HTTP 504 after MySQL has committed.

Connected runs use `IntegrationController`, `IntegrationService`, `ApprovedTargets`, `ConnectedRunner` and `TargetHttp`. The runner checks the registered origin and saved method/path against the current operator allowlist before each execution. One operation makes one or two requests, with an optional reference verification call. The two duplicate attempts use a barrier and virtual threads. The protected reference path deliberately uses the same key for the two attempts. Spring Data JPA writes the order and MySQL arbitrates collisions through a unique constraint. A losing insert rolls back, then the service reads the winning row and checks that its cart matches.

```mermaid
sequenceDiagram
    participant UI as React
    participant Lab as Retriova API
    participant Target as Reference API
    participant DB as Reference MySQL
    UI->>Lab: Run protected retry
    Lab->>Target: POST order with key K
    Target->>DB: Commit order N
    Target-->>Lab: 201 receipt N
    Note over Lab: Model client response loss
    Lab->>Target: POST same cart with key K
    Target->>DB: Resolve unique key to original row
    Target-->>Lab: 200 receipt N
    Lab->>Target: GET verified records for this workspace and run
    Target->>DB: Read scoped record IDs
    Target-->>Lab: [N]
    Lab-->>UI: Saved result and verification evidence
```

## Storage and isolation

- Retriova MySQL migration `V1__lab.sql` owns built-in experiments and checkout orders. The additive `V2__integrations.sql` adds integrations, test profiles and connected run summaries/evidence. Workspace fields participate in profile and run foreign keys. Integrations and profiles are archived on removal so old run evidence remains accessible.
- MongoDB contains ordered events with elapsed time, actual statuses, simulated client loss, and verification summaries. Existing Mongo documents with a missing source are treated as built-in traces.
- Reference MySQL owns its demo orders. The unique key scopes keys by workspace, logical run and mode. Its verification query reads rows by workspace, run and mode and returns order IDs.
- MySQL and MongoDB are separate stores. Mongo trace failure leaves the retained structured outcome with a missing-timeline indicator. Failure to write the MySQL result after target execution returns an error that explicitly says the target may already have processed the request. Reset works across stores in order and can be retried after a partial failure. Cross-store recovery relies on retrying the failed operation.
- The browser supplies an opaque workspace UUID. It is demo isolation for a single local instance. The deployment scope is one local instance.

## Observable outcomes

An external 2xx alone establishes response success. A reference result earns Verified only when the query returns the expected number of unique records and its ID set matches the actual HTTP receipts. Ordinary approved apps provide response status, duration, size and SHA-256 equality and remain Unverified after a successful run. Timeouts, bad responses and missing or mismatched verification can yield Inconclusive. Stored response bodies and raw response headers are intentionally omitted. A protected replay can have a different SHA-256 digest because its receipt marks the replay while preserving the original ID.
