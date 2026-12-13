from app.main import GrowthRequest, MODEL_VERSION, predict_growth


def request(**overrides):
    values = {
        "fhirChildId": "child-synthetic-001",
        "sourceObservationIds": ["obs-synthetic-001"],
        "ageMonths": 12,
        "sex": "F",
        "weightKg": 8.0,
        "birthWeightKg": 3.2,
    }
    values.update(overrides)
    return GrowthRequest(**values)


def test_prediction_is_advisory_and_versioned():
    result = predict_growth(request())
    assert result.modelVersion == MODEL_VERSION
    assert result.reviewRequired is True
    assert result.fhirChildId == "child-synthetic-001"


def test_outlier_returns_review_signal():
    result = predict_growth(request(weightKg=1.0))
    assert result.riskLevel == "REVIEW"
    assert result.reviewRequired is True


def test_non_synthetic_input_is_rejected():
    try:
        request(syntheticData=False)
    except ValueError as error:
        assert "synthetic data only" in str(error)
    else:
        raise AssertionError("non-synthetic input should be rejected")
