# Internal documentation

Documents for people who change Qubership Colly.

`docs/design/` is the source of truth for the behavior of the services. A change to a contract updates the design
document and the OpenAPI file in the same change.

## Design

- [applications-api.md](../design/applications-api.md) - API that lists the applications of an environment from its
  Solution Descriptor.
- [effective-set.md](../design/effective-set.md) - API that returns the effective set of an environment with UI
  overrides applied.
- [environment-properties-mapping.md](../design/environment-properties-mapping.md) - mapping of Colly attributes to
  EnvGene attributes.
- [git-repository-handling.md](../design/git-repository-handling.md) - how `envgene-inventory-service` clones, updates
  and pushes Git repositories.
- [keep-environments-on-parse-error-plan.md](../design/keep-environments-on-parse-error-plan.md) - implemented plan to
  skip only the environment that cannot be loaded during sync.
- [paramset-architecture.md](../design/paramset-architecture.md) - paramset contexts, levels, and read and write paths.
- [sync.md](../design/sync.md) - how sync turns Git content into the data served from Redis.
- [ui-override.md](../design/ui-override.md) - Override UI API: endpoints, storage layout and processing logic.
- [ui-override-versioning.md](../design/ui-override-versioning.md) - how concurrent changes to UI override parameters
  are handled.
- [envgene-inventory-service-openapi.yaml](../design/envgene-inventory-service-openapi.yaml) - OpenAPI contract of
  `envgene-inventory-service`.

## Analysis

- [ui-override.md](../analysis/ui-override.md) - problem statement and storage options for the Override UI.
- [ui-override-versioning.md](../analysis/ui-override-versioning.md) - versioning and conflict handling options for UI
  override parameters.
