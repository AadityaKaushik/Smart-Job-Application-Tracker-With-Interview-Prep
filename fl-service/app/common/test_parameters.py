from __future__ import annotations

import numpy as np
import pytest

from app.common.parameters import (
    COEF_SHAPE,
    INTERCEPT_SHAPE,
    PARAMETER_COUNT,
    flatten,
    unflatten,
    zero_parameters,
)


def test_zero_parameters_have_expected_shapes() -> None:
    coef, intercept = zero_parameters()
    assert coef.shape == COEF_SHAPE
    assert intercept.shape == INTERCEPT_SHAPE
    assert np.all(coef == 0)
    assert np.all(intercept == 0)


def test_flatten_and_unflatten_round_trip() -> None:
    params = [np.arange(COEF_SHAPE[1], dtype=np.float64).reshape(COEF_SHAPE), np.array([3.5])]
    flat = flatten(params)
    assert flat.shape == (PARAMETER_COUNT,)
    restored = unflatten(flat)
    assert np.array_equal(restored[0], params[0])
    assert np.array_equal(restored[1], params[1])


def test_flatten_rejects_unexpected_shapes() -> None:
    with pytest.raises(ValueError, match="unexpected parameter shapes"):
        flatten([np.zeros((2, COEF_SHAPE[1])), np.zeros(INTERCEPT_SHAPE)])
    with pytest.raises(ValueError, match="unexpected parameter shapes"):
        flatten([np.zeros(COEF_SHAPE), np.zeros((2,))])


def test_unflatten_rejects_wrong_vector_length() -> None:
    with pytest.raises(ValueError, match="expected a flat vector"):
        unflatten(np.zeros(PARAMETER_COUNT - 1))
