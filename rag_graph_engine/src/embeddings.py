"""Embedding providers.

`HashingEmbeddingProvider` is deterministic and offline (tests/demo).
Extension point: subclass `EmbeddingProvider` to plug a real model
(e.g. a 384-dim sentence-transformers model) without changing callers.
"""

from __future__ import annotations

from abc import ABC, abstractmethod
import hashlib
import math

from text_utils import tokenize

EMBEDDING_DIMENSIONS = 384  # must match vector(384) in infra/postgres/init.sql


class EmbeddingProvider(ABC):
    dimensions: int = EMBEDDING_DIMENSIONS
    name: str = "unnamed"  # model name/version; part of the content hash, so changing it reindexes

    @abstractmethod
    def embed(self, text: str) -> list[float]:
        """Return an L2-normalized vector of `dimensions` floats."""


class HashingEmbeddingProvider(EmbeddingProvider):
    """Signed feature hashing of tokens: bag-of-words cosine, no model download."""

    name = "hashing-v1"

    def embed(self, text: str) -> list[float]:
        vec = [0.0] * self.dimensions
        for token in tokenize(text):
            digest = hashlib.blake2b(token.encode("utf-8"), digest_size=8).digest()
            value = int.from_bytes(digest, "big")
            vec[value % self.dimensions] += 1.0 if (value >> 63) & 1 else -1.0
        norm = math.sqrt(sum(v * v for v in vec))
        return [v / norm for v in vec] if norm else vec
