# Growth Analysis Service

Python/FastAPI service for versioned, advisory child-growth analysis. This first
milestone uses a transparent synthetic baseline heuristic and returns review-required
signals only. It is not a diagnostic, treatment, or autonomous clinical decision
service.

## Run

```sh
python -m venv .venv
. .venv/bin/activate
pip install -r apps/growth-ml/requirements.txt
uvicorn app.main:app --app-dir apps/growth-ml --port 8090
```

## API

- `GET /healthz`
- `POST /api/v1/ml/growth/predict`

Input must contain a stable `fhirChildId`, synthetic observation IDs, age in months,
sex, and weight. The output includes the model version, source observations, factors,
confidence, and `reviewRequired=true`.

The baseline is deliberately labelled and reproducible. It must be replaced or
validated through a documented research process before any production use.

Development data must remain synthetic. Any future trained model must document its
dataset characteristics, evaluation procedure, model version, limitations, and API/event
contract before it is considered for production use.
