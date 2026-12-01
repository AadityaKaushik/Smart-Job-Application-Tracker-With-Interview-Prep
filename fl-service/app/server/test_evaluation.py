from __future__ import annotations

import numpy as np

from app.common.parameters import zero_parameters
from app.server.evaluation import accuracy, central_ceiling, check_set_accuracy


def test_accuracy_scores_linear_predictions() -> None:
    params = [np.array([[1.0, -1.0]]), np.array([0.0])]
    x = np.array([[2.0, 1.0], [1.0, 2.0]])
    y = np.array([1, 0])

    assert accuracy(params, x, y) == 1.0
    assert accuracy(params, x, np.array([0, 1])) == 0.0


def test_check_set_accuracy_and_central_ceiling_return_valid_probabilities() -> None:
    seed_acc = check_set_accuracy(zero_parameters())
    ceiling = central_ceiling()

    assert 0.0 <= seed_acc <= 1.0
    assert 0.5 < ceiling <= 1.0
    assert ceiling > seed_acc
