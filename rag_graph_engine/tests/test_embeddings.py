"""Testes do provedor de embeddings determinístico."""

import math

from embeddings import HashingEmbeddingProvider, EmbeddingProvider


def test_embedding_has_384_dimensions_and_unit_norm():
    """O vetor tem 384 dimensões e norma 1."""
    vec = HashingEmbeddingProvider().embed("multa contratual enterprise")
    assert len(vec) == 384
    assert math.isclose(math.sqrt(sum(v * v for v in vec)), 1.0, rel_tol=1e-9)


def test_embedding_is_deterministic():
    """O mesmo texto gera sempre o mesmo vetor."""
    provider = HashingEmbeddingProvider()
    assert provider.embed("regra de multa") == provider.embed("regra de multa")


def test_empty_text_returns_zero_vector():
    """Texto sem tokens gera vetor nulo."""
    assert sum(HashingEmbeddingProvider().embed("???")) == 0.0


def test_similar_texts_score_higher_than_unrelated():
    """Textos com termos em comum ficam mais próximos."""
    p = HashingEmbeddingProvider()
    q = p.embed("multa enterprise")
    near = p.embed("multa contratual enterprise 2.0%")
    far = p.embed("webhook retry whatsapp")
    dot = lambda a, b: sum(x * y for x, y in zip(a, b))
    assert dot(q, near) > dot(q, far)


def test_provider_is_an_extension_point():
    """Um modelo real pode implementar a interface EmbeddingProvider."""

    class Fake(EmbeddingProvider):
        dimensions = 2

        def embed(self, text):
            return [1.0, 0.0]

    assert Fake().embed("x") == [1.0, 0.0]
