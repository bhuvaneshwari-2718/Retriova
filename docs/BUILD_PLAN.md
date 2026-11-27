# Build plan

- [x] Review PR #1 head and inventory the existing React, JPA, MongoDB and Compose flows.
- [x] Build an independent reference service with an isolated database and prove its APIs.
- [x] Add workspace-scoped integration registration, approved targets and saved profiles.
- [x] Run bounded HTTP scenarios and verify target state through an explicit contract.
- [x] Persist connected run results and trace evidence.
- [x] Add connected before/after comparison while preserving the built-in demo.
- [x] Refresh the frontend and wire new screens to the API.
- [x] Exercise database, security, frontend and browser workflows.
- [x] Run the Compose stack and verify persistence across restart.
- [x] Complete documentation and publish reviewable changes back to GitHub.


## Release verification

- Existing branch: `codex/retriova-lab`, reviewed in PR #1.
- Flyway applied the additive Retriova migration and the independent target migration.
- The connected browser workflow verified two unsafe records and one protected record.
- The browser reopened both results and MongoDB traces after all six Compose services restarted. Direct reference queries confirmed the target order counts also survived.
- Docker build stages used locally cached dependencies in this workspace because its container build sandbox could not resolve the package registries.
- Approved staging enrollment and verification adapters for other targets are outside the local release scope.
