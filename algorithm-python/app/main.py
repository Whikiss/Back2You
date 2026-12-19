from datetime import datetime
from contextlib import asynccontextmanager
from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel, Field

from app.matcher import (
    ALGORITHM_VERSION,
    DEFAULT_WEIGHTS,
    FALLBACK_VERSION,
    FEATURES,
    _normalized,
    _score,
    rank_candidates,
    text_similarity as _text_similarity,
)
from app.embeddings import encoder_status, get_encoder


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Load the optional model before Uvicorn starts accepting traffic. Docker
    # health checks stay lightweight and matching never pays cold-load latency.
    get_encoder()
    yield

app = FastAPI(
    title="Back2You Matching Service",
    version="0.3.0",
    description="Explainable hybrid candidate ranking for lost and found items.",
    lifespan=lifespan,
)


class MatchItem(BaseModel):
    id: int = Field(gt=0)
    type: Literal["LOST", "FOUND"]
    title: str = Field(min_length=1, max_length=120)
    description: str = Field(max_length=5000)
    category: str = Field(max_length=80)
    location: str = Field(max_length=255)
    occurredAt: datetime | None = None
    createdAt: datetime | None = None
    vision: dict | None = None


class MatchRequest(BaseModel):
    reference: MatchItem
    candidates: list[MatchItem] = Field(max_length=200)
    limit: int = Field(default=20, ge=1, le=100)


@app.get("/internal/v1/health", tags=["matching"])
def health() -> dict[str, object]:
    semantic = encoder_status(load=False)
    return {
        "service": "algorithm-api",
        "status": "ok",
        "algorithmVersion": ALGORITHM_VERSION if semantic["available"] else FALLBACK_VERSION,
        "semanticModel": semantic["model"],
        "semanticModelAvailable": semantic["available"],
    }


@app.post("/internal/v1/matches", tags=["matching"])
def rank_matches(request: MatchRequest) -> dict:
    return rank_candidates(request.reference, request.candidates, request.limit)


__all__ = [
    "ALGORITHM_VERSION",
    "DEFAULT_WEIGHTS",
    "FALLBACK_VERSION",
    "FEATURES",
    "MatchItem",
    "MatchRequest",
    "_normalized",
    "_score",
    "_text_similarity",
    "app",
    "health",
    "rank_matches",
]
