from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel, Field, field_validator

MODEL_VERSION = "synthetic-child-growth-baseline-v1"

app = FastAPI(
    title="Adhya Advisory Growth Service",
    version="0.1.0",
    description="Synthetic, advisory child-growth signals for clinical review.",
)


class GrowthRequest(BaseModel):
    fhirChildId: str = Field(pattern=r"^child-[A-Za-z0-9.-]{1,128}$")
    sourceObservationIds: list[str] = Field(min_length=1, max_length=50)
    ageMonths: int = Field(ge=0, le=60)
    sex: Literal["M", "F"]
    weightKg: float = Field(gt=0, le=100)
    heightCm: float | None = Field(default=None, gt=0, le=200)
    birthWeightKg: float | None = Field(default=None, gt=0, le=10)
    syntheticData: bool = True

    @field_validator("syntheticData")
    @classmethod
    def require_synthetic_data(cls, value: bool) -> bool:
        if not value:
            raise ValueError("This development service accepts synthetic data only.")
        return value


class GrowthPrediction(BaseModel):
    predictionId: str
    fhirChildId: str
    modelVersion: str
    generatedAt: str
    riskLevel: Literal["NO_FLAG", "REVIEW"]
    confidence: float = Field(ge=0, le=1)
    factors: list[str]
    sourceObservationIds: list[str]
    reviewRequired: Literal[True] = True


def predict_growth(request: GrowthRequest) -> GrowthPrediction:
    """Return a transparent synthetic baseline signal, not a clinical classification."""
    birth_weight = request.birthWeightKg or 3.2
    if request.ageMonths <= 12:
        expected_weight = birth_weight + 0.45 * request.ageMonths
    else:
        expected_weight = birth_weight + 0.45 * 12 + 0.25 * (request.ageMonths - 12)

    ratio = request.weightKg / expected_weight
    factors: list[str] = ["synthetic-baseline-only", f"model-version:{MODEL_VERSION}"]
    risk: Literal["NO_FLAG", "REVIEW"] = "NO_FLAG"
    confidence = 0.50
    if ratio < 0.75 or ratio > 1.35:
        risk = "REVIEW"
        confidence = 0.55
        factors.append("weight differs materially from the synthetic baseline")
    else:
        factors.append("weight is within the synthetic baseline band")
    if request.heightCm is None:
        factors.append("height not supplied; height-for-age signal unavailable")

    from datetime import datetime, timezone
    from uuid import uuid4

    return GrowthPrediction(
        predictionId=str(uuid4()),
        fhirChildId=request.fhirChildId,
        modelVersion=MODEL_VERSION,
        generatedAt=datetime.now(timezone.utc).isoformat(),
        riskLevel=risk,
        confidence=confidence,
        factors=factors,
        sourceObservationIds=request.sourceObservationIds,
    )


@app.get("/healthz")
def health() -> dict[str, str]:
    return {"status": "UP", "service": "adhya-growth-ml", "modelVersion": MODEL_VERSION}


@app.post("/api/v1/ml/growth/predict", response_model=GrowthPrediction)
def growth_prediction(request: GrowthRequest) -> GrowthPrediction:
    return predict_growth(request)
