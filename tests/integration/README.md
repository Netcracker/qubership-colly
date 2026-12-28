# Integration tests

Black-box tests against the built service images. The test container talks to a service only over
HTTP and Docker; fixtures are mounted as Git repositories under `/git`.

## Layout

- `harness.py` — reusable Docker helpers: `DockerStack` owns an isolated network, temporary
  fixture folder, Redis container and services started from images.
- `conftest.py` — shared `docker_stack` fixture.
- `fixtures/<service>/` — test data for one service; converted to bare Git repositories at runtime.
- `<component>/` — tests and component-specific fixtures (`inventory_service/` now).

## Adding a suite for another component

1. Create `tests/integration/<component>/conftest.py` defining a factory fixture that starts
   the component from its image through `docker_stack.start_container(...)` and returns a small
   client object with the component's HTTP calls.
2. Put tests and fixtures under that component; use `docker_stack.start_redis()` when the service
   needs Redis.
3. In `.github/workflows/integration-tests.yaml`, job `integration-tests`, build the component jar and
   image next to `envgene-inventory-service` and pass its image name through an environment
   variable consumed by the fixture.
4. Put any Python dependencies into `tests/integration/requirements.txt`.

## Running locally

Build the image and run pytest with its tag:

```bash
mvn -B -DskipTests package -pl envgene-inventory-service
docker build -t qubership-colly/envgene-inventory-service:integration envgene-inventory-service
pip install -r tests/integration/requirements.txt
INVENTORY_IMAGE=qubership-colly/envgene-inventory-service:integration pytest -v tests/integration
```

Docker must be running. No `sops` or `yq` is needed on the host: they are taken from the service image.
