from __future__ import annotations

import importlib

from fastapi.testclient import TestClient

import app.main as main_module
from app.control.client_store import ClientFeatureStore
from app.server.model_registry import ModelRegistry


def test_main_module_initializes_app_and_serves_health_and_seed_model() -> None:
    reloaded = importlib.reload(main_module)

    assert isinstance(reloaded.registry, ModelRegistry)
    assert isinstance(reloaded.client_store, ClientFeatureStore)

    client = TestClient(reloaded.app)
    health = client.get("/health")
    assert health.status_code == 200
    assert health.json() == {"status": "ok"}

    model = client.get("/fl/model")
    assert model.status_code == 200
    assert model.json()["version"] == 0
