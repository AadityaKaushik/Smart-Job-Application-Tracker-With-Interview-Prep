# Cohort FL Service

The `fl-service` directory contains the federated-learning microservice built with [Flower](https://flower.dev/) and [FastAPI](https://fastapi.tiangolo.com/). It trains a local scikit-learn model on anonymised feature vectors contributed by opted-in users and aggregates updates using a differentially-private federated averaging strategy.

---

## Running locally

### 1. Create a virtual environment and install dependencies

```bash
cd fl-service
python -m venv .venv

# macOS / Linux
source .venv/bin/activate

# Windows (PowerShell)
.venv\Scripts\Activate.ps1

pip install -e ".[dev]"
```

### 2. Run the tests

```bash
pytest
```

All tests should pass. The test suite covers the control API, client feature extraction, local training, privacy utilities, the federated strategy, and the demo simulation helpers.

### 3. Start the service

```bash
FL_DEMO_ENABLED=true uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- `FL_DEMO_ENABLED=true` activates the `/fl/demo/*` endpoints (synthetic-client injection, reset, status). Omit this variable (or set it to `false`) in production.
- The service listens on `http://localhost:8000`.
- A `GET /health` endpoint returns `{"status": "ok"}` and can be used as a liveness probe.
- Interactive API docs are available at `http://localhost:8000/docs`.

