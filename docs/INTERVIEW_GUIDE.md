# Interview guide

## Project summary

Retriova reproduces an everyday reliability problem. A client can lose the response after a database commit. The built-in demo lets you see that failure safely. The Integration Hub then proves the same question against a separate service with independent persistence.

## Topics to explain from the running application

- **Where is idempotency enforced?** MySQL enforces a composite unique key for the reference order. A conflicting attempt ends its insert transaction and looks up the winner. Comparing the stored SKU and quantity catches incorrect key reuse.
- **What proves recovery?** Compare the two HTTP receipt IDs with the independently queried reference order IDs. A protected retry keeps the same ID and one record. An unsafe retry gets two IDs and two records. Identical HTTP responses alone are insufficient.
- **How is loss simulated?** Connected mode first observes a real HTTP success. It marks that response as lost from the modeled client’s perspective, then reenacts the retry. The built-in checkout can return an actual post-commit 504 to the browser.
- **Why two databases?** MySQL handles ownership relationships, uniqueness, and aggregate run questions. MongoDB stores a variable set of request events without tying trace availability to a single SQL request. Describe the independent writes and the failure indicator on an unavailable timeline.
- **How do you limit outbound risk?** Operator-approved origins and paths, a fixed method set, no redirects, no browser-selected outbound destinations, bounded bodies and deadlines, and a process-wide rate/concurrency limit.
- **How did you test it?** Explain the HTTP, MySQL, MongoDB, browser and restart checks documented in the testing guide. The tests establish correctness in the demo environment.

## Scope and tradeoffs

This is a local single-instance engineering lab. It supports an independent local sample and an explicitly approved local app. Staging enrollment, user authentication, a durable outbox and custom remote verification adapters are future work. The sample demonstrates order persistence and concurrency without payments, and All experimentation happens through approved HTTP requests.
