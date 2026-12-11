"""Comandos reproducibles de observabilidad y drift."""

import argparse
import json

from .config import Settings
from .drift import compare_features, synthetic_concept, synthetic_data
from .observability import DIMENSIONS, MetricsFilters, cohort_id, load_samples, summarize
from .reviews import ReviewStore
from .tracking import Tracking


def _numeric_leaves(values: dict, prefix: str = "") -> dict:
    result = {}
    for key, value in values.items():
        name = prefix + key
        if isinstance(value, dict):
            result.update(_numeric_leaves(value, name + "."))
        elif type(value) in (int, float):
            result[name] = value
    return result


def record_summary(tracker: Tracking, report: dict) -> dict:
    params = {"cohort_id": "recorded_analysis_runs", "min_samples": report["min_samples"], **{
        key: value for key, value in report["filters"].items() if value is not None
    }}
    metrics = {"sample_size": report["sample_size"], "group_count": len(report["groups"])}
    for index, group in enumerate(report["groups"], 1):
        prefix = f"group_{index}."
        if group["cohort_id"] is not None:
            params[prefix + "cohort_id"] = group["cohort_id"]
        params.update({prefix + key: value for key, value in group["cohort"].items() if value is not None})
        metrics.update(_numeric_leaves(group["metrics"], prefix))
    run_id = tracker.record_monitoring("observability", "recorded_analysis_runs", params, metrics, report)
    return {**report, "run_id": run_id}


def record_drift(tracker: Tracking, report: dict) -> dict:
    params = {
        "scenario": report["scenario"], "reference_id": report["reference"]["id"],
        "recent_id": report["recent"]["id"], "threshold": report["threshold"],
        "min_samples": report["min_samples"],
        **{key: value for key, value in report.get("cohort", {}).items() if value is not None},
    }
    metrics = {
        "reference_size": report["reference"]["size"], "recent_size": report["recent"]["size"],
        "alert_count": len(report["alerts"]),
    }
    if "changed_count" in report:
        metrics["changed_count"] = report["changed_count"]
        metrics["paired_sample_size"] = report["paired_sample_size"]
    for feature, result in report.get("features", report.get("input_drift", {}).get("features", {})).items():
        metrics.update({
            f"{feature}.{key}": result[key] for key in ("distance", "reference_n", "recent_n")
        })
    run_id = tracker.record_monitoring(
        "concept_drift" if "paired_labels" in report else "data_drift",
        report["source"], params, metrics, report,
    )
    return {**report, "run_id": run_id}


def run_demo(settings: Settings, filters: MetricsFilters) -> dict:
    tracker = Tracking(settings)
    samples = load_samples(tracker, ReviewStore(settings.review_db), filters)
    threshold, minimum = settings.drift_threshold, settings.drift_min_samples
    return {
        "observability": record_summary(tracker, summarize(samples, filters, minimum)),
        "no_drift": record_drift(tracker, synthetic_data(threshold, minimum, shifted=False)),
        "data_drift": record_drift(tracker, synthetic_data(threshold, minimum, shifted=True)),
        "concept_drift": record_drift(tracker, synthetic_concept(threshold, minimum)),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("summary", "demo", "data-real"))
    parser.add_argument("--provider", choices=("mock", "openai"))
    parser.add_argument("--model")
    parser.add_argument("--prompt-sha256")
    parser.add_argument("--sha")
    parser.add_argument("--dataset-sha256")
    parser.add_argument("--window-size", type=int, choices=range(2, 501), metavar="2..500", default=20)
    args = parser.parse_args()
    settings = Settings()
    filters = MetricsFilters(**{key: getattr(args, key) for key in MetricsFilters.model_fields})
    tracker = Tracking(settings)
    if args.mode == "demo":
        report = run_demo(settings, filters)
        recorded = all(part["run_id"] for part in report.values())
    else:
        samples = load_samples(tracker, ReviewStore(settings.review_db), filters)
        if args.mode == "summary":
            report = record_summary(tracker, summarize(samples, filters, settings.drift_min_samples))
        else:
            keys = {tuple(getattr(sample, key) for key in DIMENSIONS) for sample in samples}
            if len(keys) > 1 or (keys and None in next(iter(keys))):
                parser.error("Selecciona con filtros una sola cohorte de proveedor, modelo, prompt y SHA.")
            size = args.window_size
            before, after = samples[size:2 * size], samples[:size]
            before_ids = [sample.run_id for sample in before if sample.run_id]
            after_ids = [sample.run_id for sample in after if sample.run_id]
            report = compare_features(
                [sample.features for sample in before], [sample.features for sample in after],
                reference_id=cohort_id(f"previous-{size}", before_ids),
                recent_id=cohort_id(f"most-recent-{size}", after_ids),
                threshold=settings.drift_threshold, min_samples=settings.drift_min_samples,
                source="recorded_analysis_runs", scenario="observed_data_drift",
            )
            report["cohort"] = dict(zip(DIMENSIONS, next(iter(keys)))) if keys else {
                key: getattr(filters, key) for key in DIMENSIONS
            }
            report["filters"] = filters.model_dump()
            report["reference"]["run_ids"] = before_ids
            report["recent"]["run_ids"] = after_ids
            report = record_drift(tracker, report)
        recorded = bool(report["run_id"])
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if not recorded:
        parser.exit(1, "MLflow no registró todos los informes.\n")


if __name__ == "__main__":
    main()
