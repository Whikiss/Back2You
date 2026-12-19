"""Lazy CPU semantic encoder with graceful fallback.

The model runs locally through fastembed/ONNX Runtime. No item text leaves the
service host and no API key is required. If the optional model or dependency is
unavailable, callers receive None and continue with the structured matcher.
"""

from __future__ import annotations

from collections import OrderedDict
import math
import os
from pathlib import Path
import threading
from typing import Iterable

MODEL_NAME = os.getenv("MATCHING_SEMANTIC_MODEL", "BAAI/bge-small-zh-v1.5").strip()
DEFAULT_MODEL_DIR = Path(__file__).resolve().parents[1] / ".models"
MODEL_DIR = Path(os.getenv("MATCHING_MODEL_DIR", str(DEFAULT_MODEL_DIR)))
SEMANTIC_ALPHA = float(os.getenv("MATCHING_SEMANTIC_ALPHA", "0.22"))

_lock = threading.Lock()
_encoder = None
_load_attempted = False
_cache: OrderedDict[str, tuple[float, ...]] = OrderedDict()
_cache_limit = 2048


class SemanticEncoder:
    def __init__(self, model_name: str = MODEL_NAME, model_dir: Path = MODEL_DIR):
        from fastembed import TextEmbedding

        self.model_name = model_name
        self.model_dir = model_dir
        self.model_dir.mkdir(parents=True, exist_ok=True)
        self._model = TextEmbedding(model_name=model_name, cache_dir=str(self.model_dir))

    def encode(self, texts: Iterable[str]) -> list[tuple[float, ...]]:
        values = [str(text or "") for text in texts]
        missing = [text for text in dict.fromkeys(values) if text not in _cache]
        if missing:
            for text, vector in zip(missing, self._model.embed(missing)):
                normalized = _unit(vector)
                _cache[text] = normalized
                _cache.move_to_end(text)
                while len(_cache) > _cache_limit:
                    _cache.popitem(last=False)
        return [_cache[text] for text in values]


def _unit(vector) -> tuple[float, ...]:
    values = tuple(float(value) for value in vector)
    norm = math.sqrt(sum(value * value for value in values))
    return tuple(value / norm for value in values) if norm else values


def encoder_status(*, load: bool = False) -> dict:
    enabled = bool(MODEL_NAME) and os.getenv("MATCHING_DISABLE_SEMANTIC_MODEL", "0") != "1"
    encoder = get_encoder() if load else _encoder
    return {
        "enabled": enabled,
        "available": encoder is not None,
        "model": MODEL_NAME if enabled else None,
        "cacheDir": str(MODEL_DIR),
    }


def get_encoder() -> SemanticEncoder | None:
    global _load_attempted, _encoder
    if os.getenv("MATCHING_DISABLE_SEMANTIC_MODEL", "0") == "1" or not MODEL_NAME:
        return None
    if _load_attempted:
        return _encoder
    with _lock:
        if _load_attempted:
            return _encoder
        _load_attempted = True
        try:
            _encoder = SemanticEncoder()
        except Exception:
            _encoder = None
    return _encoder


def cosine_similarity(left: tuple[float, ...], right: tuple[float, ...]) -> float:
    if not left or not right or len(left) != len(right):
        return 0.0
    return max(-1.0, min(1.0, sum(a * b for a, b in zip(left, right))))


def semantic_signal(cosine: float) -> float:
    """Map BGE cosine similarity into an interpretable 0..1 relevance signal."""
    # BGE sentence embeddings have a non-zero background similarity. Calibrated
    # on Chinese campus item pairs: unrelated ~0.30-0.38, related ~0.62-0.90.
    return max(0.0, min(1.0, (cosine - 0.30) / 0.55))


def semantic_similarities(reference_text: str, candidate_texts: list[str]) -> list[tuple[float, float]] | None:
    encoder = get_encoder()
    if encoder is None:
        return None
    try:
        vectors = encoder.encode([reference_text, *candidate_texts])
    except Exception:
        return None
    reference = vectors[0]
    result = []
    for candidate in vectors[1:]:
        cosine = cosine_similarity(reference, candidate)
        result.append((cosine, semantic_signal(cosine)))
    return result

