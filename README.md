# Ephor

**Everything that happens after the scan.**

Trivy and Grype find your CVEs — thousands of them. Then the JSON scrolls off the terminal, nobody knows which ones are actually running in the cluster, and nobody tracks what got fixed. Ephor is the open-source prioritization, triage, and remediation layer for Kubernetes vulnerabilities — self-hosted, your scan data never leaves your cluster.

[Website](https://holbein.io) · [Docs](https://docs.holbein.io) · [Blog](https://holbein.io/blog) · [Scanner agent](https://github.com/holbein-io/ephor-scanner)

![Ephor dashboard](docs/images/dashboard.png)

## Features

- **Runtime-aware prioritization** — Ephor's scanner runs in-cluster, so it knows which findings are actually deployed. It combines that with CISA KEV and FIRST EPSS exploitation data to sort findings into clear priority tiers (P0–P3), surfacing the ones that are running, exploitable, and fixable ahead of a long list ranked only by CVSS.
- **Unreported CVEs** — Ephor indexes the SBOM of every running image and cross-checks it against every CVE the scanner has found anywhere in the fleet, by exact package and version. When a known vulnerable package sits in a running image the scanner did not flag, it surfaces as a short, KEV-and-EPSS-ranked review list.
- **Unified dashboard** — severity breakdowns, trend charts, and search across every image and namespace
- **Triage workflows** — status management, comments, and a full audit trail
- **Policies** — standing decisions that apply to every finding they match, now and later, and can end by themselves when a fix appears or the finding becomes exploitable
- **Jira export** — triage decisions, policies and remediations become Jira issues that Ephor keeps current, and a remediation is verified once the finding is gone from the scans
- **SBOMs** — stored per image, downloadable from the finding, with package search across images
- **Scan ingestion REST API**
- Multi-arch container images (amd64/arm64)

## Architecture

```
                 +-----------------+
                 |    Dashboard    |
                 | (React / Nginx) |
                 +--------+--------+
                          |
                     HTTP /api/v1
                          |
                 +--------v--------+
                 |       API       |
                 | (Spring Boot)   |
                 +--------+--------+
                          |
                       JDBC
                          |
                 +--------v--------+
                 |   PostgreSQL    |
                 +-----------------+
```

**Tech stack:** Java 25, Spring Boot 4.2, React 19, TypeScript, Vite, Tailwind CSS, PostgreSQL 17

## Quick Start

Prerequisites: [Docker](https://docs.docker.com/get-docker/) and [Docker Compose](https://docs.docker.com/compose/install/).

```bash
git clone https://github.com/holbein-io/ephor.git
cd ephor
docker compose up --build
```

Open [http://localhost:3000](http://localhost:3000) to access the dashboard.

> In the default Docker Compose configuration, authentication is bypassed and a development user is automatically injected. This is intended for local development only.

## Local Development

### API

Prerequisites: JDK 25, a running PostgreSQL instance (or start one with Docker Compose).

```bash
# Start only PostgreSQL
docker compose up postgres -d

# Run the API
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/ephor \
SPRING_DATASOURCE_USERNAME=ephor \
SPRING_DATASOURCE_PASSWORD=ephor \
AUTH_DEV_ENABLED=true \
./gradlew :api:bootRun
```

The API is available at `http://localhost:8080/api/v1`.

Swagger UI is off by default. With `SPRINGDOC_API_DOCS_ENABLED=true` and `SPRINGDOC_SWAGGER_UI_ENABLED=true` it is served at `http://localhost:8080/api/v1/swagger-ui/index.html`, and the raw OpenAPI spec at `http://localhost:8080/api/v1/api-docs`.

### Dashboard

Prerequisites: Node.js >= 22.

```bash
cd dashboard/app
npm install
npm run dev
```

The dashboard is available at `http://localhost:3000` and auto-proxies `/api` requests to the API on port 8080.

### Running Tests

```bash
# API tests
./gradlew :api:test

# Dashboard tests
cd dashboard/app && npm test
```

## Kubernetes Deployment

A Helm chart is provided in `charts/ephor/`.

```bash
helm install ephor charts/ephor \
  --set api.auth.oidc.issuerUri=https://idp.example.com/realms/ephor \
  --set api.auth.oidc.audience=ephor-app
```

The API does not start without an OIDC issuer and audience. See the [authentication guide](https://docs.holbein.io/guide/authentication).

### Key Configuration Values

| Value | Description | Default |
|---|---|---|
| `ingress.enabled` | Enable ingress resource | `false` |
| `ingress.className` | Ingress class name | `""` |
| `postgresql.enabled` | Deploy bundled PostgreSQL | `true` |
| `externalDatabase.host` | External database hostname (when `postgresql.enabled=false`) | `""` |
| `api.image.tag` | API image tag | Chart `appVersion` |
| `dashboard.image.tag` | Dashboard image tag | Chart `appVersion` |
| `api.resources.limits.memory` | API memory limit | `1Gi` |

To use an external database instead of the bundled PostgreSQL:

```bash
helm install ephor charts/ephor \
  --set postgresql.enabled=false \
  --set externalDatabase.host=db.example.com \
  --set externalDatabase.password=secret
```

See `charts/ephor/values.yaml` for the full list of configurable values.

## Configuration

All runtime configuration follows the 12-factor methodology and is managed through environment variables.

| Variable | Description | Default |
|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC connection string, e.g. `jdbc:postgresql://localhost:5432/ephor` | _(required)_ |
| `SPRING_DATASOURCE_USERNAME` | Database username | _(required)_ |
| `SPRING_DATASOURCE_PASSWORD` | Database password | _(required)_ |
| `AUTH_OIDC_ISSUER_URI` | Issuer URL of the OIDC provider whose tokens the API accepts | _(required)_ |
| `AUTH_OIDC_AUDIENCE` | Audience the tokens must carry | _(required)_ |
| `AUTH_OIDC_GROUPS_CLAIM` | Token claim holding group or role values | `groups` |
| `AUTH_OIDC_ROLES_<ROLE>` | Claim values granting a role (`VIEWER`, `ANALYST`, `LEAD`, `ADMIN`, `SCANNER`) | the role's group name, e.g. `ephor-admins` |
| `AUTH_DEV_ENABLED` | Inject a development user instead of validating tokens | `false` |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | Structured log format (`ecs`, `logstash`, or blank) | _(none)_ |
| `PORT` | Server listen port | `8080` |

## Project Structure

```
ephor/
  api/              Spring Boot API service
  dashboard/app/    React dashboard (Vite + TypeScript)
  charts/ephor/     Helm chart for Kubernetes deployment
  docs/             Project documentation
  docker-compose.yml
```

## Contributing

Contributions are welcome. Please read our [Contributing Guide](CONTRIBUTING.md) for details on the development workflow, commit conventions, and pull request process.

All contributors must sign our [Contributor License Agreement](CLA.md) before their first pull request can be accepted. A GitHub Action will guide you through the process automatically.

## License

This project is licensed under the [GNU Affero General Public License v3.0](LICENSE).
