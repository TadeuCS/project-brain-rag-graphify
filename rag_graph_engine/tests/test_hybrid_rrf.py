"""Testes da fusão Reciprocal Rank Fusion."""

import pytest

from semantic_search import reciprocal_rank_fusion


def test_rrf_orders_by_combined_rank():
    """Documento bem posicionado nas duas listas vence."""
    fused = reciprocal_rank_fusion([["a", "b", "c"], ["b", "a", "d"]], weights=[1, 1], k=60)
    assert {d for d, _ in fused[:2]} == {"a", "b"}
    assert fused[2][0] in {"c", "d"}
    assert {d for d, _ in fused} == {"a", "b", "c", "d"}
    assert fused[0][1] >= fused[-1][1]


def test_rrf_weights_change_the_winner():
    """Peso maior numa lista inverte o vencedor."""
    lists = [["a", "b"], ["b", "a"]]
    assert reciprocal_rank_fusion(lists, [3, 1])[0][0] == "a"
    assert reciprocal_rank_fusion(lists, [1, 3])[0][0] == "b"


def test_rrf_rejects_mismatched_weights():
    """Número de pesos diferente do de listas é erro."""
    with pytest.raises(ValueError):
        reciprocal_rank_fusion([["a"]], [1, 2])
