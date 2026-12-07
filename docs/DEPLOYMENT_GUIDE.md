# Deploy Retriova to Railway

**Release status** · Prepared for Railway. Public provisioning and URL verification are pending the owner’s Railway account, GitHub app authorization, and spending approval.

Railway is the proposed host because the stack can use one project, private DNS, durable volumes and a web-only HTTPS domain. Use a paid plan with enough resources for three application containers and three databases. The current Railway pages were inaccessible from the verification workspace, so confirm current plan rates, included usage, resource limits, and volumes before approving billing. [Railway pricing](https://railway.com/pricing) · [Private networking](https://docs.railway.com/guides/private-networking) · [Volumes](https://docs.railway.com/reference/volumes)

## Cost and capacity

Budget initially for **3–5 GB of aggregate memory** and three small persistent volumes. The two JVMs and three databases should stay online. A trial or small free allocation is unsuitable for a permanent recruiter link. For rough planning, at an illustrative $10 per GB-month, 3–5 GB alone would cost $30–50 per month before CPU, volume storage, network egress and any plan adjustments. This is a budgeting example. Use your dashboard rates and measurements for a quote. Keep one replica per service. If the available plan or budget cannot support the stack, a secured Docker Compose VPS with HTTPS, automated backups and at least 4 GB RAM is an alternative.

## 1. Authorize the platform

1. Review the deployment PR. Merge it yourself when ready, or select its branch explicitly for a staging deployment.
2. Sign in to Railway on your Windows browser and create an empty project after reviewing the current resource and billing terms.
3. In Railway, choose **New → GitHub Repo**. In GitHub’s installation prompt, select only `bhuvaneshwari-2718/Retriova`. Authorize it using your own account.
4. Approve a plan and spending limit only when you are ready to fund the deployment. Monitor project usage and configure an alert or hard limit if your plan offers one. A limit that stops services will also take the public link offline.

## 2. Create the databases

Create three services in one Railway project and environment using the following versioned Docker images. Attach the volumes before first startup. Use unique, random secrets for each database, preferably URL-safe letters and digits when constructing MongoDB URIs. Use Railway **Variables** for secrets and references. Keep the services private.

| Service | Image | Volume mount | Variables |
| --- | --- | --- | --- |
| `mysql` | `mysql:8.4` | `/var/lib/mysql` | `MYSQL_DATABASE=retriova`, `MYSQL_USER=retriova`, unique `MYSQL_PASSWORD`, distinct `MYSQL_ROOT_PASSWORD` |
| `target-db` | `mysql:8.4` | `/var/lib/mysql` | `MYSQL_DATABASE=retriova_target`, `MYSQL_USER=target`, unique `MYSQL_PASSWORD`, distinct `MYSQL_ROOT_PASSWORD` |
| `mongo` | `mongo:8.0` | `/data/db` | `MONGO_INITDB_ROOT_USERNAME` and a unique `MONGO_INITDB_ROOT_PASSWORD` |

Initial database user variables are applied on an empty volume. To rotate credentials on an existing database, change the user in the database itself first, then update application references and redeploy. Keep the MySQL application users scoped to their own schema. For MongoDB, configure a dedicated `readWrite` user on `retriova` when your deployment allows private console access, then reference that user in `MONGO_URI`.

## 3. Create the application services

Create three services from the same GitHub repository and selected branch. In each service’s settings, set the root directory and the **Config File Path** independently. The config path is repository-root-relative. Each service uses the Dockerfile in its own root, one replica, and a status-only `/healthz` check.

| Service | Root Directory | Config File Path | Port | Domain |
| --- | --- | --- | --- | --- |
| `sample-target` | `/sample-target-app` | `/railway/sample-target.toml` | `8081` | Private |
| `api` | `/backend` | `/railway/api.toml` | `8080` | Private |
| `web` | `/frontend` | `/railway/web.toml` | `8080` | Generate an HTTPS domain |

Set the following variables using Railway’s variable editor. Service names in the table must match private DNS names.

| Service | Variable | Value |
| --- | --- | --- |
| sample-target | `SPRING_PROFILES_ACTIVE` / `PORT` | `production` / `8081` |
| sample-target | `TARGET_MYSQL_URL` | `jdbc:mysql://target-db.railway.internal:3306/retriova_target?connectTimeout=3000&socketTimeout=6000` |
| sample-target | `TARGET_MYSQL_USER` / `TARGET_MYSQL_PASSWORD` | Reference the `target-db` application credentials |
| api | `SPRING_PROFILES_ACTIVE` / `PORT` | `production` / `8080` |
| api | `MYSQL_URL` | `jdbc:mysql://mysql.railway.internal:3306/retriova?connectTimeout=3000&socketTimeout=6000` |
| api | `MYSQL_USER` / `MYSQL_PASSWORD` | Reference the `mysql` application credentials |
| api | `MONGO_URI` | `mongodb://USER:PASSWORD@mongo.railway.internal:27017/retriova?authSource=admin&serverSelectionTimeoutMS=3000&socketTimeoutMS=6000` for a bootstrap user. Set the auth database to `retriova` for a user created there. URL-encode user/password characters when needed. |
| api | `RETRIOVA_SAMPLE_ORIGIN` | `http://sample-target.railway.internal:8081` |
| api | `RETRIOVA_SESSION_SECRET` | Base64-encoded random 32 bytes or more. Keep it stable across restarts. |
| web | `PORT` / `RETRIOVA_API_PORT` | `8080` / `8080` |
| web | `RETRIOVA_API_HOST` | `api.railway.internal` |

To generate a session secret locally with PowerShell 7, run the following and paste the result into the private variable editor.

```powershell
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

Deploy databases first, then sample-target and API, then web. The Retriova API refuses Railway startup unless public demo mode is active. Watch build and deployment logs, check both Flyway migrations, and confirm readiness before adding the domain. In the **web** service only, open **Settings → Networking → Public Networking → Generate Domain** and select port 8080. Copy the actual HTTPS URL from Railway. Confirm that the other services have zero public domains and zero TCP proxies.

## Public demo operating limits

The API assigns signed Secure, HttpOnly, SameSite=Strict visitor cookies. A workspace expires after 24 hours and can make 60 mutations during that period. The API caps stored visitor sessions at 500 and concurrent incoming API requests at 16. The runner retains its two-operation outbound limit, four-second attempt deadline and 32 KiB response cap. The Nginx gateway caps inbound bodies at 16 KiB. Cleanup processes expired workspaces in bounded batches and retries partial failures. Keep the single-replica API topology while the rate and admission controls are process-local.

## 4. Verify and operate

- Open the public URL in a fresh browser and follow the [production checklist](PRODUCTION_CHECKLIST.md). Paste the verified URL in the README only after the checks pass.
- In Railway, inspect **Deployments → View Logs** for failures and **Metrics/Usage** for per-service memory, CPU, volume growth and egress. If Flyway reports a failure, inspect the affected migration and database access before retrying. Never clear a database volume to resolve startup.
- Redeploy the application services from the approved commit for updates. Keep the session secret stable. For a restart, start database services first and wait for connectivity before restarting the two Spring services and web.
- For rollback, remove public traffic if needed, then redeploy the last compatible release. The public-mode release is the minimum safe public version. Earlier local-only versions must run behind a disabled public domain. V3 is additive, so rollback within compatible versions can retain its tables. For an incompatible future migration, restore to new volumes from a tested backup before switching connections.
- Back up all three volumes through the provider when supported. Keep separately encrypted logical exports with `mysqldump --single-transaction` for each schema and `mongodump --archive --gzip` for the trace database. Quiesce writes for a cross-store-consistent recovery point. Test imports to isolated databases using `mysql` and `mongorestore --archive --gzip`. Apply a retention policy to exports consistent with the visitor-data policy.
- To take the demo offline, remove the web public domain and disable automatic redeployments. Stop the services where supported. Stopped persistent volumes can still incur charges. Export required data before separately choosing to remove paid storage or the project.
