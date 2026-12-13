# ML Weight & Growth Service (`ml-service`)

**Stack:** Python 3.12 + FastAPI + scikit-learn / XGBoost + `confluent-kafka` (or `aiokafka`)

## Purpose
Analyzes maternal gestational weight gain and child WHO growth trajectories (weight/height-for-age) to predict risk levels and future weight trends.

## How to Implement
1. **Setup Environment:** Add `requirements.txt` (`fastapi`, `uvicorn`, `scikit-learn`, `pandas`, `numpy`, `pydantic`, `aiokafka`).
2. **Feature Engineering:**
   - Maternal: gestational week (from LMP), baseline BMI, weight gain velocity (`kg/week`), BP/glucose flags.
   - Child: age in months, birth weight, WHO LMS z-score velocity.
3. **Endpoints (`app.py`):**
   - `POST /predict/weight` → Synchronous prediction for clinician UI (`predictedWeightKg`, `riskLevel`, `confidence`, `factors`).
   - `GET /healthz` → Readiness check.
4. **Kafka Worker:**
   - Consume `clinical.observations.recorded` (filter for weight/growth LOINC `29463-7`).
   - Run inference and publish `ml.predictions.weight` keyed by `fhirPatientId`.
5. **Containerization:** Add `Dockerfile` (`python:3.12-slim`) and wire into `docker-compose.yml`.
