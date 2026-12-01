from __future__ import annotations

import numpy as np
import pytest
from flwr.common import Code, parameters_to_ndarrays

from app.common.parameters import PARAMETER_COUNT, flatten, zero_parameters
from app.server.round_runner import StubClientProxy, build_fit_result, run_round
from app.server.strategy import MinCohortFedAvg


def test_stub_client_proxy_methods_raise_not_implemented() -> None:
    proxy = StubClientProxy(cid="client-1")
    with pytest.raises(NotImplementedError):
        proxy.get_properties(None, None, None)
    with pytest.raises(NotImplementedError):
        proxy.get_parameters(None, None, None)
    with pytest.raises(NotImplementedError):
        proxy.fit(None, None, None)
    with pytest.raises(NotImplementedError):
        proxy.evaluate(None, None, None)
    with pytest.raises(NotImplementedError):
        proxy.reconnect(None, None, None)


def test_build_fit_result_and_run_round_cover_accepted_and_refused() -> None:
    delta = np.full(PARAMETER_COUNT, 0.01)
    proxy, fit_res = build_fit_result("c1", delta, 12)
    assert proxy.cid == "c1"
    assert fit_res.status.code == Code.OK
    assert fit_res.num_examples == 12
    assert flatten(parameters_to_ndarrays(fit_res.parameters)) == pytest.approx(delta)

    strategy = MinCohortFedAvg(min_cohort=2)
    refused = run_round(strategy, 1, zero_parameters(), [("c1", delta, 5)])
    assert refused.accepted is False
    assert refused.participant_count == 1

    accepted = run_round(strategy, 2, zero_parameters(), [("c1", delta, 5), ("c2", delta, 5)])
    assert accepted.accepted is True
    assert accepted.participant_count == 2
    assert accepted.filtered_count == 0
