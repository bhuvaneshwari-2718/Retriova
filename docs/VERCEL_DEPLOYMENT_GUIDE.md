# Vercel-first deployment

**Status** · Deployment preparation and local verification. A Vercel project, authenticated provider accounts, managed databases and a verified public HTTPS URL are pending owner approval.

## Architecture and provider validation

Vercel hosts the Vite build and one Node HTTP gateway. Requests stay on the Vercel origin in the browser. The gateway sends them over TLS to one Caddy origin on a Docker VPS. The two existing Spring Boot services run continuously on the VPS’s private Compose network. Spring verifies a server-only gateway key before opening a visitor session. The reference service and database ports have no public Compose bindings.

Use one **DigitalOcean Managed MySQL 8** instance with two schemas and separately scoped Flyway/application users. Use **MongoDB Atlas** for the event database. Both data services use TLS and restrict client connectivity to the VPS. The browser and Vercel gateway have no database credentials.

Vercel’s published Node builder supports Web HTTP handlers, and its configuration package exposes experimental service definitions with builders and Lambda runtimes. Those artifacts did not establish support for these two Dockerfiles, private service bindings, account eligibility, or the JVM startup and execution characteristics. The verification workspace could not access Vercel’s official documentation and pricing pages directly. This release uses core Vite and Node HTTP Function features. Reevaluate an all-Vercel container topology if Vercel confirms container support, private routing, instance lifecycle, and budget for both Java services on your account. [Vite](https://vercel.com/docs/frameworks/frontend/vite) · [Vercel documentation](https://vercel.com/docs) · [Vercel limits](https://vercel.com/docs/limits) · [Official Node builder](https://www.npmjs.com/package/@vercel/node) · [Configuration package](https://www.npmjs.com/package/@vercel/config)

The gateway is stateless and can scale independently. It caps incoming bodies at 16 KiB, response bodies at 1 MiB, upstream requests at 25 seconds, and Function duration at 30 seconds. The Java service retains the fixed sample allowlist, signed browser cookie, per-visitor limits and 24-hour cleanup. Global admission and mutation budgets are durable in MySQL. Keep one Java API replica for its process-local concurrency limits and scheduled cleanup.

## Cost and account approvals

Confirm all prices, regions, plan terms, MySQL version and available quotas in the providers’ consoles before enabling billing. For planning, a VPS allowance of $12–24 USD/month, MySQL allowance of $15–30/month and MongoDB allowance of $8–30/month would total approximately **$35–84/month** before Vercel plan charges, DNS, backups or egress. These ranges are budgeting assumptions, not current quotes. Start with a VPS sized for roughly 2 vCPU and 2–4 GiB RAM for Caddy and both JVMs. Databases have separate allocations. Verify Vercel Hobby eligibility for your portfolio and current Function allowances before selecting a plan. [Vercel pricing](https://vercel.com/pricing) · [DigitalOcean pricing](https://www.digitalocean.com/pricing) · [Atlas pricing](https://www.mongodb.com/pricing)

## 1. Prepare the private Java origin

1. Review the Vercel PR. Its base is the deployment-security branch in PR #2. Release the approved commit or select the Vercel branch explicitly during testing.
2. After authorizing spending, create the VPS and a DNS A record for the origin hostname you control. Allow TCP 80 and 443 for Caddy and restrict SSH to your administrative access. Keep the Spring and database ports private.
3. On Managed MySQL, create dedicated `retriova` and `retriova_target` schemas and individual users. Grant each user read, write and Flyway DDL access only to its schema. Pin or verify a compatible MySQL 8 version. Authorize the VPS network or fixed egress address in the database firewall.
4. Create an Atlas database user with `readWrite` on the `retriova` event database. Allow the VPS egress address alone in Atlas Network Access. Use the Atlas TLS SRV connection string and limit the connection pool.
5. Export your MySQL provider’s CA certificate, check its fingerprint against the provider dashboard, and import it into a PKCS#12 truststore. Run this with Java’s `keytool` on the VPS. The truststore holds public CA material only.

```bash
keytool -importcert -alias managed-mysql-ca -file provider-ca.pem \
  -keystore /opt/retriova/mysql-ca.p12 -storetype PKCS12
```

Set a store password when prompted and make the truststore readable by the container UID 10001. Store the following values in an untracked, permission-restricted environment file on the VPS. Generate a random 32-byte hex key for the gateway and a separate random 32-byte base64 secret for signing cookies. Keep those values out of the browser build variables and source control.

| Variable | Setting |
| --- | --- |
| `RETRIOVA_ORIGIN_DOMAIN` | Your origin DNS hostname, without scheme or path |
| `RETRIOVA_GATEWAY_SECRET` | 64 hex characters shared only with the Vercel Function |
| `RETRIOVA_SESSION_SECRET` | Stable base64 signing secret, held only by Spring |
| `RETRIOVA_TRUSTSTORE` | Absolute host path to the PKCS#12 CA store |
| `MYSQL_URL`, `MYSQL_USER`, `MYSQL_PASSWORD` | Main JDBC URL and scoped credentials |
| `TARGET_MYSQL_URL`, `TARGET_MYSQL_USER`, `TARGET_MYSQL_PASSWORD` | Reference JDBC URL and separate credentials |
| `MONGO_URI` | TLS-enabled Atlas URI for `retriova` with scoped credentials |

Add these JDBC parameters to both URLs. URL-encode the truststore password if needed.

```text
sslMode=VERIFY_IDENTITY&trustCertificateKeyStoreUrl=file:/run/retriova/truststore.p12&trustCertificateKeyStoreType=PKCS12&trustCertificateKeyStorePassword=STORE_PASSWORD&connectTimeout=3000&socketTimeout=6000
```

Set a bounded Atlas client pool and timeouts. For example, append `maxPoolSize=15&serverSelectionTimeoutMS=3000&connectTimeoutMS=3000&socketTimeoutMS=6000` using the correct query delimiter. Preserve TLS verification on both drivers.

From the repository root on the VPS:

```bash
docker compose --env-file /opt/retriova/host.env -f deploy/vercel/compose.yaml up --build -d
docker compose --env-file /opt/retriova/host.env -f deploy/vercel/compose.yaml ps
docker compose --env-file /opt/retriova/host.env -f deploy/vercel/compose.yaml logs --tail=100 api sample-target gateway
```

Check the API and reference Flyway startup messages. From another machine, verify that `https://YOUR_ORIGIN/api/session` returns 403 without the server key. Keep all ingress to the reference application and databases disabled. Use provider-managed backups and validate restores into separate schemas before switching credentials.

## 2. Import into Vercel

1. Sign in to [Vercel](https://vercel.com/). Choose **Add New → Project → Import Git Repository**.
2. In GitHub’s Vercel App installation prompt, choose **Only select repositories** and authorize `bhuvaneshwari-2718/Retriova`. Return to Vercel and import it.
3. Pick **Vite**, set **Root Directory** to `frontend`, and select Node.js 24 in project settings if available. The config supplies `npm run build`, the `dist` output, API forwarding and the SPA route fallback. Set the **Production Branch** to the reviewed release branch or merge the PR yourself before deploying from main.
4. Under **Environment Variables**, add `RETRIOVA_ORIGIN=https://YOUR_ORIGIN` and `RETRIOVA_GATEWAY_SECRET` for the intended deployment environment. Use sensitive variables if available. These go into the Function runtime. Use a Preview scope only if you also want that preview to connect to the origin.
5. Select **Deploy**. In **Deployments**, open the deployment and copy the HTTPS URL for the production alias. Inspect build and Function logs there. After changing variables, redeploy. After backend changes, redeploy the compatible VPS commit and confirm Flyway/readiness before updating the frontend.

## 3. Verify the actual public deployment

On the Windows development machine, install Node.js and run these steps in PowerShell after the real URL is issued. Replace the example value with your verified deployment URL.

```powershell
npm --prefix frontend ci
Push-Location frontend
npx playwright install chromium
$env:RETRIOVA_URL = 'https://YOUR_REAL_VERCEL_DOMAIN'
$env:RETRIOVA_EXPECT_PUBLIC = 'true'
npm run test:e2e
Pop-Location
```

Confirm the browser walkthrough validates two distinct unsafe orders and one original protected order, evidence and timelines, deep-link refreshes, mobile navigation and visitor isolation. Restart the VPS app services and run `npm run test:e2e -- --resume` from `frontend` before the test session expires. Add the real Vercel URL to README only after passing these checks.

Use the Vercel Deployment rollback for the frontend and the last compatible backend Git revision on the VPS. If a migration is incompatible, restore managed backups into isolated schemas first. To take the demo offline, remove the public Vercel alias and stop the origin gateway. Persistent storage can incur charges while application services are stopped.
