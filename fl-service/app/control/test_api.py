from __future__ import annotations

import numpy as np
import pytest
from fastapi.testclient import TestClient

from app.common.parameters import zero_parameters
from app.common.schema import FEATURE_COUNT
from app.control.api import ClientFeaturesPayload, create_app, demo_enabled
from app.control.client_store import ClientFeatureStore
from app.server.model_registry import ModelRegistry, run_and_publish_round
from app.server.strategy import MinCohortFedAvg

def test_health_returns_ok() -> None:
    registry = ModelRegistry(zero_parameters())
    client = TestClient(create_app(registry))

    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_get_current_model_returns_version_zero_initially() -> None:
    registry = ModelRegistry(zero_parameters())
    client = TestClient(create_app(registry))

    response = client.get("/fl/model")

    assert response.status_code == 200
    body = response.json()
    assert body["version"] == 0
    assert len(body["parameters"]) == 25

def test_get_current_model_reflects_a_published_round() -> None:
    registry = ModelRegistry(zero_parameters())
    strategy = MinCohortFedAvg(min_cohort=3)
    client_updates = [(f"c{i}", np.full(25, 0.04), 5) for i in range(3)]
    run_and_publish_round(registry, strategy, server_round=1, client_updates=client_updates)

    client = TestClient(create_app(registry))
    body = client.get("/fl/model").json()

    assert body["version"] == 1
    assert body["round_number"] == 1
    assert body["participant_count"] == 3

def test_a_refused_round_leaves_the_endpoint_serving_the_previous_version() -> None:
    registry = ModelRegistry(zero_parameters())
    strategy = MinCohortFedAvg(min_cohort=3)

    good_updates = [(f"c{i}", np.full(25, 0.04), 5) for i in range(3)]
    run_and_publish_round(registry, strategy, server_round=1, client_updates=good_updates)

    client = TestClient(create_app(registry))
    before = client.get("/fl/model").json()

    too_few_updates = [("a", np.full(25, 0.05), 5), ("b", np.full(25, 0.05), 5)]
    result = run_and_publish_round(registry, strategy, server_round=2, client_updates=too_few_updates)
    assert result.accepted is False

    after = client.get("/fl/model").json()
    assert after == before
    assert after["version"] == 1

def test_get_a_specific_version_by_number() -> None:
    registry = ModelRegistry(zero_parameters())
    client = TestClient(create_app(registry))

    response = client.get("/fl/model/0")

    assert response.status_code == 200
    assert response.json()["version"] == 0

def test_get_an_unknown_version_returns_404() -> None:
    registry = ModelRegistry(zero_parameters())
    client = TestClient(create_app(registry))

    response = client.get("/fl/model/42")

    assert response.status_code == 404


def test_client_features_payload_validator_rejects_wrong_length() -> None:
    with pytest.raises(ValueError, match="expected exactly"):
        ClientFeaturesPayload._exactly_the_schema_length([0.1])
    valid = [0.1] * FEATURE_COUNT
    assert ClientFeaturesPayload._exactly_the_schema_length(valid) == valid


def test_demo_enabled_reads_environment(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("FL_DEMO_ENABLED", raising=False)
    assert demo_enabled() is False
    monkeypatch.setenv("FL_DEMO_ENABLED", "TRUE")
    assert demo_enabled() is True


def test_delete_synthetic_clients_endpoint_and_demo_models_listing() -> None:
    store = ClientFeatureStore()
    store.put("real-user", 1, np.zeros(FEATURE_COUNT))
    client = TestClient(create_app(ModelRegistry(zero_parameters()), store, demo=True))

    assert client.put("/fl/demo/synthetic-clients", json={"count": 4, "seed": 1}).status_code == 200
    assert client.get("/fl/demo/status").json() == {
        "synthetic_clients": 4,
        "real_clients": 1,
        "noise_levels": [1.0, 0.5, 0.25],
    }

    deleted = client.delete("/fl/demo/synthetic-clients")
    assert deleted.status_code == 204
    assert list(store.all()) == ["real-user"]

    models = client.get("/fl/models").json()
    assert models["central_ceiling"] is not None
    assert 0.5 < models["central_ceiling"] <= 1.0

    disabled = TestClient(create_app(ModelRegistry(zero_parameters()), store, demo=False))
    assert disabled.delete("/fl/demo/synthetic-clients").status_code == 404
    assert disabled.get("/fl/models").json()["central_ceiling"] is None
