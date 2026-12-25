# Qubership Colly Configuration Guide

## Helm Charts Overview

The Qubership Colly Helm chart provides a complete deployment solution for Kubernetes environments with support for OIDC authentication and Redis storage.

## Configuration Parameters

### Global Configuration

| Parameter           | Description                           | Default           |
|---------------------|---------------------------------------|-------------------|
| `NAMESPACE`         | Kubernetes namespace for deployment   | `qubership-colly` |
| `CLOUD_PUBLIC_HOST` | Public host for ingress configuration | -                 |

### Envgene Inventory Service (`colly.envgeneInventoryService`)

| Parameter                  | Description                                                                                               | Default                                               |
|----------------------------|-----------------------------------------------------------------------------------------------------------|-------------------------------------------------------|
| `image`                    | Container image                                                                                           | `ghcr.io/netcracker/envgene-inventory-service:latest` |
| `serviceName`              | Service name                                                                                              | `envgene-inventory-service`                           |
| `projectRepoUrl`           | Git URL of the project configuration repository                                                           | -                                                     |
| `projectRepoGitToken`      | Git token for cloning the project repository (see [Git Token Configuration](#git-token-configuration))    | -                                                     |
| `gitTokens`                | Per-region Git tokens for instance repositories (see [Git Token Configuration](#git-token-configuration)) | `[]`                                                  |
| `agePrivateKey`            | age private key for encrypted instance repositories, or a list of keys during rotation (see [Encrypted Instance Repositories](#encrypted-instance-repositories)) | - |
| `cronSchedule`             | Synchronization schedule (cron)                                                                           | `0 0/2 * * * ?`                                       |
| `cloudCoreSupport`         | Enable Cloud Core integration                                                                             | `false`                                               |
| `idp.url`                  | OIDC auth server URL                                                                                      | -                                                     |
| `idp.clientId`             | OIDC client ID                                                                                            | `envgene-inventory-service`                           |
| `idp.clientSecret`         | OIDC client secret                                                                                        | -                                                     |
| `redis.hosts`              | Redis connection URL                                                                                      | `redis://redis-master.redis:6379`                     |
| `redis.username`           | Redis username                                                                                            | -                                                     |
| `redis.password`           | Redis password                                                                                            | -                                                     |
| `ports.http`               | HTTP port                                                                                                 | `8080`                                                |
| `ingress.className`        | Ingress class name                                                                                        | `alb`                                                 |
| `ingress.http.annotations` | Ingress annotations map                                                                                   | ALB internet-facing annotations                       |

### Environment Operational Service (`colly.environmentOperationalService`)

| Parameter          | Description                             | Default                                                     |
|--------------------|-----------------------------------------|-------------------------------------------------------------|
| `image`            | Container image                         | `ghcr.io/netcracker/environment-operational-service:latest` |
| `serviceName`      | Service name                            | `environment-operational-service`                           |
| `cronSchedule`     | Cluster synchronization schedule (cron) | `0 0/1 * * * ?`                                             |
| `configMapVersionsEnabled` | Load the versions ConfigMap to determine Clean Installation Date (set `false` to skip) | `true` |
| `cloudCoreSupport` | Enable Cloud Core integration           | `false`                                                     |
| `idp.url`          | OIDC auth server URL                    | -                                                           |
| `idp.clientId`     | OIDC client ID                          | `environment-operational-service`                           |
| `idp.clientSecret` | OIDC client secret                      | -                                                           |
| `redis.hosts`      | Redis connection URL                    | `redis://redis-master.redis:6379`                           |
| `redis.username`   | Redis username                          | -                                                           |
| `redis.password`   | Redis password                          | -                                                           |
| `sdPatterns`       | Map of SD classification regex patterns | `product: (?i)product`, `project: (?i)project`              |
| `monitoring`       | List of monitoring metric definitions   | Running Pods, Failed Deployments                            |
| `ports.http`       | HTTP port                               | `8080`                                                      |

### UI Service (`colly.uiService`)

| Parameter                  | Description             | Default                                |
|----------------------------|-------------------------|----------------------------------------|
| `image`                    | Container image         | `ghcr.io/netcracker/ui-service:latest` |
| `serviceName`              | Service name            | `ui-service`                           |
| `uiEnabled`                | Enable UI               | `true`                                 |
| `idp.url`                  | OIDC auth server URL    | -                                      |
| `idp.clientId`             | OIDC client ID          | `colly`                                |
| `ports.http`               | HTTP port               | `3000`                                 |
| `ingress.className`        | Ingress class name      | `alb`                                  |
| `ingress.http.annotations` | Ingress annotations map | ALB internet-facing annotations        |

## Installation Examples

### Basic Installation
```bash
helm install qubership-colly ./charts/qubership-colly -n my-namespace
```

### Production Installation
```bash
helm install qubership-colly ./charts/qubership-colly \
  --set NAMESPACE=colly-prod \
  --set CLOUD_PUBLIC_HOST=apps.company.com \
  --set colly.envgeneInventoryService.projectRepoUrl=https://github.com/company/project-configs.git \
  --set colly.envgeneInventoryService.projectRepoGitToken=ghp_yourtoken \
  --set "colly.envgeneInventoryService.gitTokens[0].region=cn" \
  --set "colly.envgeneInventoryService.gitTokens[0].token=ghp_cn_token" \
  --set colly.envgeneInventoryService.idp.url=https://auth.company.com/realms/colly \
  --set colly.envgeneInventoryService.idp.clientSecret=secret \
  --set colly.environmentOperationalService.idp.url=https://auth.company.com/realms/colly \
  --set colly.environmentOperationalService.idp.clientSecret=secret \
  --set colly.uiService.idp.url=https://auth.company.com/realms/colly
```

### Custom Values File
```yaml
# values-prod.yaml
NAMESPACE: colly-prod
CLOUD_PUBLIC_HOST: apps.company.com

colly:
  envgeneInventoryService:
    image: ghcr.io/netcracker/envgene-inventory-service:v1.0.0
    projectRepoUrl: https://github.com/company/project-configs.git
    projectRepoGitToken: ghp_yourtoken
    gitTokens:
      - region: cn
        token: ghp_cn_token
      - region: mb
        token: ghp_mb_token
    cronSchedule: "0 0/5 * * * ?"
    idp:
      url: https://auth.company.com/realms/colly
      clientId: envgene-inventory-service
      clientSecret: secret
    redis:
      hosts: redis://redis-master.redis:6379
      username: admin
      password: secure_password
    ingress:
      className: nginx
      http:
        annotations:
          nginx.ingress.kubernetes.io/ssl-redirect: "true"

  environmentOperationalService:
    image: ghcr.io/netcracker/environment-operational-service:v1.0.0
    cronSchedule: "0 0/5 * * * ?"
    idp:
      url: https://auth.company.com/realms/colly
      clientId: environment-operational-service
      clientSecret: secret
    redis:
      hosts: redis://redis-master.redis:6379
      username: admin
      password: secure_password

  uiService:
    image: ghcr.io/netcracker/ui-service:v1.0.0
    idp:
      url: https://auth.company.com/realms/colly
      clientId: colly
    ingress:
      className: nginx
      http:
        annotations:
          nginx.ingress.kubernetes.io/ssl-redirect: "true"
```

```bash
helm install qubership-colly ./charts/qubership-colly -f values-prod.yaml
```

## Generated Resources

The Helm chart creates the following Kubernetes resources:

1. **Deployment** - Main application deployment with environment variables
2. **Service** - ClusterIP service exposing port 8080
3. **Ingress** - Ingress configuration with dynamic hostname
4. **Secret** - Stores sensitive data (DB credentials, IDP secrets)

## Upgrade

```bash
# Upgrade with new values
helm upgrade qubership-colly netcracker/qubership-colly \
  --set colly.image=ghcr.io/netcracker/qubership-colly:v1.1.0

# Upgrade with values file
helm upgrade qubership-colly netcracker/qubership-colly -f values-prod.yaml
```

## Uninstall

```bash
helm uninstall qubership-colly
```

## Troubleshooting

### Common Issues

1. **Database Connection Issues**
    - Verify database credentials in secret
    - Check network policies and security groups
    - Ensure PostgreSQL is accessible from cluster

2. **OIDC Authentication Issues**
    - Verify client ID and secret configuration
    - Check OIDC provider URL accessibility
    - Ensure realm and client are properly configured
    - For service-to-service calls, ensure Service Accounts are enabled in Keycloak

3. **Git Repository Access Issues**
    - Verify repository URL and credentials
    - Check network egress policies
    - Ensure proper authentication tokens
   - For project repository: check `COLLY_EIS_PROJECT_REPO_GIT_TOKEN` is set correctly
   - For instance repositories: check that either an explicit `token` is set in `parameters.yaml` or
     `COLLY_EIS_GIT_TOKENS_<REGION>` is configured for the repository's region, or for the default region
     if it has none (see [Git Token Configuration](#git-token-configuration))
   - A failed repository does not fail the sync, and manual sync still returns 204: look for `Failed to sync`
     in the inventory service log (see [Synchronization](design/sync.md#failures))
   - An environment that disappeared may have a broken `env_definition.yml`: look for `Failed to load environment`,
     `No YAML content in` or `No inventory in` in the same log (see [Broken files](design/sync.md#broken-files))

4. **Redis Connection Issues**
    - Verify Redis is running and accessible
    - Check `QUARKUS_REDIS_HOSTS` configuration
    - In Docker Compose, ensure infra profile is running

5. **Service Communication Issues**
    - Verify all services are healthy: `docker-compose ps`
    - Check logs for authentication errors: `docker-compose logs -f [service-name]`
    - Ensure proper network connectivity between services

### Debugging

#### Kubernetes Deployment

```bash
# Check pod logs
kubectl logs deployment/qubership-colly -n <namespace>

# Check pod status
kubectl get pods -n <namespace>

# Check secrets
kubectl get secrets -n <namespace>

# Check ingress
kubectl get ingress -n <namespace>
```

#### Docker Compose Deployment

```bash
# View all service status
docker-compose ps

# View logs for specific service
docker-compose logs -f inventory-service
docker-compose logs -f operational-service
docker-compose logs -f ui-service

# View logs for infrastructure
docker-compose logs -f keycloak
docker-compose logs -f redis

# Restart a specific service
docker-compose restart inventory-service

# Check health endpoints
curl http://localhost:8081/q/health
curl http://localhost:8080/q/health
curl http://localhost:3000/colly/v2/ui-service/health
```

### Testing Configuration

```bash
# Get user token
USER_TOKEN=$(curl -s -X POST http://localhost:8180/realms/quarkus/protocol/openid-connect/token \
  -d "client_id=ui-service" \
  -d "client_secret=secret" \
  -d "grant_type=password" \
  -d "username=alice" \
  -d "password=alice" | jq -r '.access_token')

# Test authenticated endpoint
curl -H "Authorization: Bearer $USER_TOKEN" http://localhost:8081/colly/v2/inventory-service/clusters
```

## Application Configuration

### Environment Variables

#### Inventory Service

| Variable                           | Description                                                                                                                                                                                                   | Default                           |
|------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------|
| `COLLY_EIS_PROJECT_REPO_URL`       | Git repository URL for project configurations (see [Project Configuration Guide](PROJECT_CONFIGURATION.md))                                                                                                   | -                                 |
| `COLLY_EIS_PROJECT_REPO_FOLDER`    | Local folder for cloned project repository                                                                                                                                                                    | `/tmp/project-git`                |
| `COLLY_EIS_CLOUD_PASSPORT_FOLDER`  | Local folder for cloned Cloud Passport repositories                                                                                                                                                           | `/tmp/cloud-passport`             |
| `COLLY_EIS_PROJECT_REPO_GIT_TOKEN` | Git token for cloning the project repository                                                                                                                                                                  | -                                 |
| `COLLY_EIS_GIT_TOKENS_<REGION>`    | Git token for the given region (e.g. `COLLY_EIS_GIT_TOKENS_CN`). Used to clone instance repositories when no explicit token is set on the repository. See [Git Token Configuration](#git-token-configuration) | -                                 |
| `COLLY_EIS_GIT_DEFAULT_REGION`     | Region assumed for instance and dcl repositories without `region`                                                                                                                                             | `cn`                              |
| `COLLY_EIS_SOPS_AGE_KEYS`          | age private keys, one per line, for encrypted instance repositories. See [Encrypted Instance Repositories](#encrypted-instance-repositories) | - |
| `COLLY_EIS_SOPS_BINARY`            | Path to the `sops` binary. Dev mode and tests use `sops` from `PATH` | `/usr/local/bin/sops` |
| `COLLY_EIS_CRON_SCHEDULE`          | Synchronization schedule for inventory data                                                                                                                                                                   | `0 * * * * ?`                     |
| `QUARKUS_OIDC_AUTH_SERVER_URL`     | OIDC provider URL (e.g., Keycloak realm URL)                                                                                                                                                                  | -                                 |
| `QUARKUS_OIDC_CLIENT_ID`           | OIDC client ID                                                                                                                                                                                                | `colly-envgene-inventory-service` |
| `QUARKUS_OIDC_CREDENTIALS_SECRET`  | OIDC client secret                                                                                                                                                                                            | -                                 |
| `QUARKUS_REDIS_HOSTS`              | Redis connection URL                                                                                                                                                                                          | `redis://localhost:6379`          |

#### Operational Service

| Variable                                                                         | Description                                                  | Default                                 |
|----------------------------------------------------------------------------------|--------------------------------------------------------------|-----------------------------------------|
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_CRON_SCHEDULE`                            | Cluster synchronization schedule                             | `0 * * * * ?`                           |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_MONITORING_<NAME>_NAME`                   | Define custom monitoring metric name                         | -                                       |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_MONITORING_<NAME>_QUERY`                  | Query that calculates metric for environment                 | -                                       |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_CLUSTER_RESOURCE_LOADER_THREAD_POOL_SIZE` | Parallel processing threads                                  | 5                                       |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_CONFIG_MAP_VERSIONS_NAME`                 | Name of the config map in namespace with installation status | `versions`                              |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_CONFIG_MAP_VERSIONS_ENABLED`              | Load the versions config map to determine Clean Installation Date (set `false` to skip) | `true` |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_CONFIG_MAP_VERSIONS_DATA_FIELD_NAME`      | Data field name in config map with installed component info  | `solution-descriptors-summary`          |
| `QUARKUS_REST_CLIENT_ENVGENE_INVENTORY_SERVICE_URL`                              | Inventory service URL                                        | `http://localhost:8081`                 |
| `QUARKUS_OIDC_AUTH_SERVER_URL`                                                   | OIDC provider URL (e.g., Keycloak realm URL)                 | -                                       |
| `QUARKUS_OIDC_CLIENT_ID`                                                         | OIDC client ID                                               | `colly-environment-operational-service` |
| `QUARKUS_OIDC_CREDENTIALS_SECRET`                                                | OIDC client secret                                           | -                                       |
| `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_SD_<TYPE>_PATTERN`                        | Regex pattern for classifying deployment items by type       | See [SD Patterns](#sd-patterns)         |
| `QUARKUS_OIDC_CLIENT_SERVICE_CLIENT_GRANT_TYPE`                                  | Grant type for service-to-service calls                      | `client`                                |
| `QUARKUS_REDIS_HOSTS`                                                            | Redis connection URL                                         | `redis://redis:6379`                    |

#### UI Service

| Variable                                        | Description                              | Default                        |
|-------------------------------------------------|------------------------------------------|--------------------------------|
| `QUARKUS_HTTP_PORT`                             | HTTP port for UI service                 | `3000`                         |
| `QUARKUS_REST_CLIENT_INVENTORY_SERVICE_URL`     | Inventory service URL                    | `http://localhost:8081`        |
| `QUARKUS_REST_CLIENT_OPERATIONAL_SERVICE_URL`   | Operational service URL                  | `http://localhost:8080`        |
| `QUARKUS_OIDC_AUTH_SERVER_URL`                  | OIDC provider URL                        | `http://localhost:8180/realms/quarkus` |
| `QUARKUS_OIDC_CLIENT_ID`                        | OIDC client ID                           | `ui-service`                   |
| `QUARKUS_OIDC_CREDENTIALS_SECRET`               | OIDC client secret                       | -                              |

## Git Token Configuration

Inventory service uses two types of Git tokens:

### Project Repository Token

Used exclusively to clone the **project Git repository** (the repo containing `parameters.yaml` files that define
projects and their instance repositories).

| Configuration        | Value                                               |
|----------------------|-----------------------------------------------------|
| Helm parameter       | `colly.envgeneInventoryService.projectRepoGitToken` |
| Environment variable | `COLLY_EIS_PROJECT_REPO_GIT_TOKEN`                  |
| Application property | `colly.eis.project.repo.git.token`                  |

### Per-Region Instance Repository Tokens

Used for **instance repositories** (Cloud Passport repositories listed in `parameters.yaml`), both reading and
writing, and for **dcl repositories**, which are only read. The token is resolved in this order:

1. If `token` is explicitly set on the repository in `parameters.yaml` — use it.
2. If `token` is not set but `region` is — look up the token configured for that region.
3. If neither `token` nor `region` is set — look up the token of the default region
   (`colly.eis.git.default-region`, `cn` unless configured).
4. If no token is found — the repository is skipped and the error is logged, the sync of the others continues
   (see [Synchronization](design/sync.md#failures)).

**Helm configuration:**

```yaml
colly:
  envgeneInventoryService:
    gitTokens:
      - region: cn
        token: ghp_token_for_cn_region
      - region: mb
        token: ghp_token_for_mb_region
```

**Environment variables (alternative to Helm):**

```bash
COLLY_EIS_GIT_TOKENS_CN=ghp_token_for_cn_region
COLLY_EIS_GIT_TOKENS_MB=ghp_token_for_mb_region
```

**Example `parameters.yaml` showing all cases:**

```yaml
repositories:
  # Explicit token — region token is not used
  - type: envgeneInstance
    url: https://gitlab.com/my-org/repo-with-token.git
    branch: main
    token: ghp_explicit_token

  # No token, region set — uses COLLY_EIS_GIT_TOKENS_CN
  - type: envgeneInstance
    url: https://gitlab.cn/my-org/cn-repo.git
    branch: main
    region: cn

  # No token, no region — uses the default region: COLLY_EIS_GIT_TOKENS_CN
  - type: envgeneInstance
    url: https://gitlab.com/my-org/default-region-repo.git
    branch: main
```

## Encrypted Instance Repositories

Inventory service reads instance repositories whose credential files are encrypted with
[SOPS](https://github.com/getsops/sops) and [age](https://github.com/FiloSottile/age), for example by EnvGene.
It decrypts only the Cloud Passport creds file (`cloud-passport/<cluster>-creds.yml` or `passport-creds.yml`), which
holds the cluster token. The file is decrypted in memory, the copy on disk stays encrypted.

Encryption is detected by the top-level `sops` key of the file, so there is no setting per repository, and encrypted
and plaintext repositories can be used together. No key is needed if all repositories are plaintext.

### Who does what

| Side                           | Responsibility                                                                             |
|--------------------------------|--------------------------------------------------------------------------------------------|
| Colly operator                 | Generates, stores and rotates the age key pair, passes the private key to Colly            |
| Instance repository maintainer | Encrypts the Cloud Passport creds so that the public key of Colly is one of the recipients |

A dedicated key pair for Colly is recommended: it can be revoked without changing the keys of other systems. Any key
that can decrypt the file works, both classic (`age1...`) and post-quantum (`age1pq1...`).

### Setup

Update Colly and pass the key **before** the repository is encrypted. Versions without SOPS support take the encrypted
text as the cluster token and lose access to the cluster.

1. Generate a key pair and get its public key:

   ```bash
   age-keygen -o colly-age-key.txt
   age-keygen -y colly-age-key.txt
   ```

2. Pass the private key (the line that starts with `AGE-SECRET-KEY-`) to Colly:

   ```yaml
   colly:
     envgeneInventoryService:
       agePrivateKey: <age private key>
   ```

   The chart stores the key in the Secret of the service. Without Helm, set `COLLY_EIS_SOPS_AGE_KEYS`
   (property `colly.eis.sops.age-keys`), one key per line.

3. In the instance repository, add the public key of Colly to the recipients. In EnvGene it is the `PUBLIC_AGE_KEYS`
   variable, a comma-separated list. Keep the EnvGene key in it.
4. Add the recipient to the files that are already encrypted. The EnvGene pre-commit hook skips encrypted files, so
   use `sops updatekeys` with a key that can decrypt them now. `sops-config.yaml` must list **all** recipients:

   ```yaml
   creation_rules:
     - age: "<EnvGene public key>,<Colly public key>"
   ```

   ```bash
   sops --config sops-config.yaml updatekeys --yes \
     environments/<cluster>/cloud-passport/<cluster>-creds.yml
   ```

Files encrypted for `age1pq1...` recipients need a recent SOPS version: 3.13.3 works, 3.9.0 and older fail with
`unknown type "AGE-SECRET-KEY-PQ-"`.

### Key rotation

1. Pass both private keys in `agePrivateKey` as a list and redeploy:

   ```yaml
   colly:
     envgeneInventoryService:
       agePrivateKey:
         - <old age private key>
         - <new age private key>
   ```

2. Replace the old public key with the new one in the recipients and update the encrypted files.
3. Remove the old private key and redeploy.

The service reads the keys only at start. The chart restarts the pod when its Secret changes; without Helm, restart
the service after each key change.

### When a file cannot be decrypted

The cluster is loaded with an empty token, also if it had a token before. Its other properties and environments are
updated from Git as usual (see [Synchronization](design/sync.md#failures)). Until the problem is fixed, Colly has no
access to the cluster, so its live state is not updated. The error is logged on every sync:

| Text in the log                             | Cause                                                             |
|---------------------------------------------|-------------------------------------------------------------------|
| `no age private key is configured`          | Colly has no key                                                  |
| `any of the recipients`                     | The public key of Colly is not among the recipients of the file   |
| `failed to parse 'SOPS_AGE_KEY'`            | The configured key is malformed                                   |
| `MAC mismatch`                              | The file was changed after encryption without SOPS                |

## Docker Compose Configuration

### Profiles

The Docker Compose setup uses profiles to manage different service groups:

- **infra**: Infrastructure services (PostgreSQL, Redis, Keycloak)
- **apps**: Application services (inventory-service, operational-service, ui-service)

### Usage Examples

```bash
# Start infrastructure only
docker-compose --profile infra up -d

# Start applications only (assumes infrastructure is running)
docker-compose --profile apps up --build -d

# Start everything
docker-compose --profile infra --profile apps up --build -d

# Or use the convenience script
./docker-start.sh
```

### Service Configuration

#### Infrastructure Services

- **PostgreSQL**: Port 5432, database: `postgres`, user/password: `postgres`
- **Redis**: Port 6379, Alpine image
- **Keycloak**: Port 8180, admin/admin, realm: `quarkus`

## OIDC Authentication Configuration

### Application Types

Each service uses a specific OIDC application type:

- **inventory-service**: `service` - Validates Bearer tokens from users and services
- **operational-service**: `service` - Uses client credentials grant for service-to-service calls
- **ui-service**: `hybrid` - Handles browser login and API calls

### Keycloak Client Configuration

Required settings for each client in Keycloak:

**inventory-service & ui-service**:
- Client Authentication: ON (confidential)
- Standard Flow: ON
- Direct Access Grants: ON
- Service Accounts: OFF

**operational-service**:
- Client Authentication: ON (confidential)
- Standard Flow: ON
- Direct Access Grants: ON
- **Service Accounts: ON** (required for client_credentials flow)


## Redis Configuration

Redis is used as a caching layer to improve performance:

```properties
# Production
quarkus.redis.hosts=redis://redis:6379

# Development (with Docker)
quarkus.redis.hosts=redis://localhost:6379

# Dev mode (auto-start container)
%dev.quarkus.redis.devservices.enabled=true
```

## Monitoring Integration

Qubership Colly supports custom monitoring queries that are executed against your monitoring system:

```properties
# Define custom metrics in operational-service
colly.environment-operational-service.monitoring."running-pods".name=Running Pods
colly.environment-operational-service.monitoring."running-pods".query=your_prometheus_query{namespace=~"{namespace}"}

colly.environment-operational-service.monitoring."failed-deployments".name=Failed Deployments
colly.environment-operational-service.monitoring."failed-deployments".query=your_prometheus_query2{namespace=~"{namespace}"}
```

The `{namespace}` placeholder is automatically replaced with the actual namespace names for each environment.

### Example Configuration

```properties
# application.properties for operational-service
colly.environment-operational-service.monitoring."custom-metric".name=Custom Metric Name
colly.environment-operational-service.monitoring."custom-metric".query=your_prometheus_query{namespace=~"{namespace}"}
```

## ACHKA Integration

The Operational Service integrates with ACH Kubernetes Agent (ACHKA) to load deployment operations data for
environments. ACHKA provides information about deployed solution descriptors (SDs), their versions, and deployment
statuses.

### How It Works

During each synchronization cycle, the Operational Service:

1. Reads the `ACHKA_URL` from the cloud passport's `devops` section
2. Queries the ACHKA API (`/v2/public/versions`) for each environment's namespaces
3. Groups the response by deployment session ID
4. Classifies each SD as `PRODUCT`, `PROJECT`, or `UNKNOWN` using configurable regex patterns
5. Determines deployment status (`SUCCESS` or `FAILED`) based on individual application statuses
6. Stores deployment operations with timestamps on the environment

If ACHKA is unavailable or returns an error, the service logs the error and continues without deployment data.

### Cloud Passport Configuration

ACHKA URL is configured in the cloud passport file under the `devops` section:

```yaml
devops:
  ARGOCD_URL: https://argocd.example.com
  ACHKA_URL: https://ach-kubernetes-agent.example.com
```

### SD Patterns

SD (Solution Descriptor) patterns are used to classify deployment items into types (e.g., product or project). Patterns
are Java regular expressions matched against the SD name using `Matcher.find()` (substring match).

Default patterns:

| Type      | Pattern       | Matches                                             |
|-----------|---------------|-----------------------------------------------------|
| `product` | `(?i)product` | Any SD name containing "product" (case-insensitive) |
| `project` | `(?i)project` | Any SD name containing "project" (case-insensitive) |

#### Configuring via Helm Values

```yaml
colly:
  environmentOperationalService:
    sdPatterns:
      product: "(?i)product"
      project: "(?i)project"
```

Each entry in `sdPatterns` generates an environment variable `COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_SD_<TYPE>_PATTERN`.
To add a new type, simply add a new entry:

```yaml
sdPatterns:
  product: "(?i)product"
  project: "(?i)project"
  service: "(?i)service"
```

#### Configuring via Environment Variables

```bash
COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_SD_PRODUCT_PATTERN=(?i)product
COLLY_ENVIRONMENT_OPERATIONAL_SERVICE_SD_PROJECT_PATTERN=(?i)project
```

If an SD name does not match any pattern, it is classified as `UNKNOWN`.

---

