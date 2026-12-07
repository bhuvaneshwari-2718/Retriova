# Production release checklist

## Repository and owner approval

- [ ] Review the deployment PR and choose the exact GitHub revision to release.
- [ ] Verify Railway’s current plan limits, billing estimate and storage terms. Approve spending through the owner account.
- [ ] Authorize only the Retriova repository for Railway access.
- [ ] Provision both MySQL volumes and MongoDB storage before starting the app services.

## Private environment

- [ ] Keep both Spring services and three databases private. Confirm zero public domains and zero TCP proxies on them.
- [ ] Set the production profiles, fixed sample origin, stable private cookie-signing secret and distinct database credentials.
- [ ] Confirm the three application readiness checks, Flyway validation and no sensitive errors in gateway responses.
- [ ] Configure backups, cost monitoring and a compatible rollback revision.

## Public-domain acceptance

- [ ] Generate the HTTPS domain on `web` only. Verify `/healthz` returns 200 and a deep SPA link loads.
- [ ] Run `npm --prefix frontend run test:e2e` with `RETRIOVA_URL` set to the new URL and `RETRIOVA_EXPECT_PUBLIC=true` after installing Playwright Chromium.
- [ ] Confirm unsafe retry shows HTTP 201/201 and two unique verified target order IDs. Confirm protected retry shows 201/200 and one verified record with the same receipt ID.
- [ ] Confirm experiments, dashboard aggregates, detail pages and Mongo timelines render, including at a narrow viewport.
- [ ] From a separate private window, open the first window’s connected result link. Expect a not-found result and independent dashboard totals.
- [ ] Confirm the sample is the only approved integration target. Check request limits and cross-origin rejection using authorized demo requests.
- [ ] Restart all services in order. Before the session expires, rerun browser automation with `--resume` and confirm both result timelines persist.
- [ ] Verify the URL from a browser outside Railway and outside the developer laptop’s local stack. Add the verified live link to README, then use it on the resume.

## Local release evidence

The six-service Compose verification used the production profiles, fresh isolated volumes and authenticated databases. Chromium verified both connected retry outcomes and an independent visitor’s inability to read the first visitor’s result. After restarting all six services, the original browser reopened its results and MongoDB timelines. Direct queries on the private reference network confirmed the target orders still existed. Railway deployment and public HTTPS acceptance remain pending.
