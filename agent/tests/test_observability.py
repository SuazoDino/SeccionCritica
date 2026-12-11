import json
import os
import tempfile
import unittest
from collections import Counter
from pathlib import Path

from fastapi.testclient import TestClient

from app.config import Settings
from app.drift import compare_features, jensen_shannon, synthetic_concept, synthetic_data
from app.main import create_app
from app.monitor import run_demo
from app.observability import AnalysisSample, Features, MetricsFilters, aggregate, percentile, summarize
from app.reviews import ReviewStore
from app.schemas import AnalyzeResponse, ReviewDecision
from app.tracking import Tracking
from test_mlops import release_database

SHA = "42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd"


class MetricTests(unittest.TestCase):
    def test_interpolated_percentiles_and_empty_sample(self):
        self.assertEqual(percentile([40, 10, 30, 20], 0.5), 25)
        self.assertAlmostEqual(percentile([10, 20, 30, 40], 0.95), 38.5)
        self.assertEqual(percentile([42], 0.95), 42)
        self.assertIsNone(percentile([], 0.5))

    def test_rates_and_coverage_keep_unknown_distinct_from_zero(self):
        samples = [
            AnalysisSample(latency_ms=10, iterations=2, valid_citations=3, invalid_citations=1,
                           termination="completed", validation_status="valid", timeout=False, review_status="approved"),
            AnalysisSample(latency_ms=20, iterations=1, termination="completed",
                           validation_status="insufficient_evidence", timeout=False, review_status="changes_requested"),
            AnalysisSample(termination="timeout", validation_status="incomplete", timeout=True, review_status="rejected"),
            AnalysisSample(termination="provider_error", review_status="pending"),
        ]
        result = aggregate(samples)
        self.assertEqual(result["analysis_count"], 4)
        self.assertEqual(result["error_rate"], 0.5)
        self.assertEqual(result["timeouts"], 1)
        self.assertEqual(result["coverage"]["timeouts"], 3)
        self.assertEqual(result["mean_react_iterations"], 1.5)
        self.assertEqual(result["insufficient_evidence_rate"], 0.5)
        self.assertEqual(result["valid_citation_ratio"], 0.75)
        self.assertAlmostEqual(result["approval_rate"], 1 / 3)
        unknown = aggregate([AnalysisSample()])
        self.assertIsNone(unknown["timeouts"])
        self.assertIsNone(unknown["reviews"]["pending"])
        self.assertIsNone(unknown["approval_rate"])
        self.assertEqual(aggregate([samples[0]])["timeouts"], 0)

    def test_grouping_separates_mock_model_prompt_and_revision(self):
        samples = [
            AnalysisSample(provider=provider, model=model, prompt_sha256=prompt, sha=sha, latency_ms=latency)
            for provider, model, prompt, sha, latency in (
                ("mock", "mock-v1", "p1", "s1", 10), ("openai", "a", "p1", "s1", 100),
                ("openai", "b", "p1", "s1", 200), ("openai", "a", "p2", "s1", 300),
                ("openai", "a", "p1", "s2", 400),
            )
        ]
        report = summarize(samples, MetricsFilters(), 5)
        self.assertEqual(report["sample_size"], 5)
        self.assertEqual({group["metrics"]["latency_p50_ms"] for group in report["groups"]}, {10, 100, 200, 300, 400})


class DriftTests(unittest.TestCase):
    def test_equal_and_disjoint_distributions(self):
        self.assertEqual(jensen_shannon(Counter(a=3, b=6), Counter(a=1, b=2)), 0)
        self.assertEqual(jensen_shannon(Counter(a=8), Counter(b=10)), 1)
        self.assertIsNone(jensen_shannon(Counter(), Counter(b=10)))
        self.assertEqual(synthetic_data(0.3, 5, False)["alerts"], [])
        self.assertEqual(len(synthetic_data(0.3, 5, True)["alerts"]), 4)

    def test_small_samples_and_missing_features(self):
        report = compare_features(
            [Features("known", 0, 0, ())], [Features("new", 0)],
            reference_id="ref", recent_id="new", threshold=0.3, min_samples=2,
            source="synthetic", scenario="small_test",
        )
        self.assertEqual(report["alerts"], [])
        self.assertEqual(report["features"]["category"]["status"], "insufficient")
        self.assertIsNone(report["features"]["category"]["distance"])
        self.assertEqual(report["features"]["context_chars"]["recent_n"], 0)
        self.assertEqual(report["features"]["context_chars"]["reference_counts"], {"0-0": 1})

    def test_thresholds_and_new_labels(self):
        def compare(threshold):
            return compare_features(
                [Features("a")] * 10, [Features("a")] * 5 + [Features("b")] * 5,
                reference_id="ref", recent_id="recent", threshold=threshold, min_samples=5,
                source="synthetic", scenario="threshold_test",
            )
        self.assertEqual(compare(0.3)["alerts"], ["category"])
        self.assertEqual(compare(0.9)["alerts"], [])
        self.assertEqual(compare(0.9)["features"]["category"]["new_categories"], ["b"])

    def test_synthetic_concept_changes_expected_labels_for_same_inputs(self):
        report = synthetic_concept(0.3, 5)
        self.assertEqual(report["source"], "synthetic")
        self.assertEqual(report["changed_case_ids"], ["room-30", "room-35", "room-40", "room-45", "room-50", "room-55"])
        self.assertEqual(report["input_drift"]["alerts"], [])
        self.assertTrue(all(item["distance"] == 0 for item in report["input_drift"]["features"].values()))
        self.assertIsNone(report["real_concept_drift"])
        self.assertIsNone(report["provider_model_regression"])
        self.assertIsNone(report["prompt_change"])


class MonitoringIntegrationTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="sc-monitor-")
        self.addCleanup(temporary.cleanup)
        root = Path(temporary.name)
        self.settings = Settings(
            provider="mock", mlflow_enabled=True, mlflow_dir=root / "mlflow", review_db=root / "reviews.sqlite3",
        )
        self.addCleanup(release_database, self.settings)

    def test_endpoint_uses_recorded_analysis_and_sqlite_decision(self):
        with TestClient(create_app(self.settings)) as client:
            empty = client.get("/metrics/summary")
            self.assertEqual(empty.json()["sample_size"], 0)
            response = client.post("/analyze", json={
                "question": "¿Dónde aparece MatriculaCommandService?", "revision": SHA, "category": "arquitectura",
            })
            self.assertEqual(response.status_code, 200, response.text)
            result = response.json()
            self.assertEqual(result["tracking_status"], "recorded")
            decision = ReviewStore(self.settings.review_db).decide(
                result["analysis_id"], ReviewDecision(status="approved", notes="local"), lambda _: False,
            )
            self.assertEqual(decision.mlflow_sync, "failed")
            filtered = client.get("/metrics/summary", params={"provider": "mock", "sha": SHA})
            self.assertEqual(filtered.status_code, 200, filtered.text)
            report = filtered.json()
            self.assertEqual(report["filters"]["sha"], SHA)
            self.assertEqual(report["sample_size"], 1)
            self.assertEqual(report["groups"][0]["metrics"]["reviews"]["approved"], 1)
            self.assertEqual(report["groups"][0]["metrics"]["valid_citation_ratio"], 1)
            self.assertEqual(client.get("/metrics/summary", params={"provider": "openai"}).json()["sample_size"], 0)
        run = Tracking(self.settings)._client().get_run(result["run_id"])
        self.assertEqual(run.data.tags["question_category"], "arquitectura")
        self.assertEqual(run.data.tags["timed_out"], "false")
        self.assertGreater(run.data.metrics["context_chars"], 0)

    def test_demo_registers_distinct_mlflow_runs_without_altering_analyses(self):
        tracker = Tracking(self.settings)
        analysis = AnalyzeResponse(
            analysis_id="sample", sha=SHA, provider="mock", answer="",
            facts=[], evidence=[], inferences=[], warnings=[], recommendations=[],
            latency_ms=8, validation_status="incomplete", termination="timeout",
        )
        original = tracker.record_analysis(analysis, timed_out=True)
        self.assertIsNotNone(original)
        outcome = run_demo(self.settings, MetricsFilters(provider="mock"))
        self.assertTrue(all(report["run_id"] for report in outcome.values()))
        client = tracker._client()
        recorded = client.get_run(outcome["data_drift"]["run_id"])
        self.assertEqual(recorded.data.tags["source"], "synthetic")
        self.assertEqual(recorded.data.metrics["category.distance"], 1)
        with tempfile.TemporaryDirectory(prefix="sc-monitor-artifacts-") as directory:
            path = client.download_artifacts(recorded.info.run_id, "data_drift.json", directory)
            self.assertEqual(json.loads(Path(path).read_text(encoding="utf-8"))["alerts"], outcome["data_drift"]["alerts"])
        self.assertEqual([run.info.run_id for run in tracker.analysis_runs()], [original])
        self.assertEqual(outcome["observability"]["groups"][0]["metrics"]["timeouts"], 1)


@unittest.skipUnless(os.getenv("ARCH_RUN_OBSERVABILITY_DEMO") == "1", "demostración local opcional")
class PersistentDemoTests(unittest.TestCase):
    def test_demo_records_persistent_reports_on_existing_runs(self):
        result = run_demo(Settings(provider="mock"), MetricsFilters(provider="mock"))
        self.assertTrue(all(report["run_id"] for report in result.values()))
        print("OBSERVABILITY_DEMO " + json.dumps(result, ensure_ascii=True))
