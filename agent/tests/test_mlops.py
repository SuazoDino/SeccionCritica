import json
import os
import tempfile
import time
import unittest
from hashlib import md5
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

from app.config import Settings
from app.evaluate import evaluate, load_dataset, select_cases
from app.git_tools import Repository
from app.main import create_app
from app.tracking import PROMPT_SHA256, Tracking

ROOT = Path(__file__).resolve().parents[2]
DATASET = ROOT / "agent/datasets/evaluation.jsonl"
CI_FIXTURE = Path(__file__).with_name("fixtures") / "evaluation.jsonl"
DATASET_SHA256 = "97d1bbefd1a3e21d2ebe3f93bae854ec2816ec35e695dfe08fec41104e182696"
SAMPLE = {"question": "¿Dónde aparece MatriculaCommandService?", "revision": "42f4fbc"}
REVIEW_AUTH = {"Authorization": "Bearer reviewer-test-token"}


def demo_settings(directory: Path) -> Settings:
    return Settings(
        repo=ROOT, provider="mock", api_key=None, review_token="reviewer-test-token",
        mlflow_enabled=True, mlflow_dir=directory / "mlflow", review_db=directory / "reviews.sqlite3",
    )


def release_database(settings: Settings):
    if (settings.mlflow_dir / "tracking.sqlite3").exists():
        # MLflow conserva el pool de SQLAlchemy por URI. Libera el archivo para
        # que TemporaryDirectory pueda retirarlo en Windows.
        Tracking(settings)._client()._tracking_client.store.engine.dispose()


class TrackingTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="sc-review-")
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        self.settings = demo_settings(self.directory)
        self.addCleanup(release_database, self.settings)

    def analyze(self):
        with TestClient(create_app(self.settings)) as client:
            response = client.post("/analyze", json=SAMPLE)
        self.assertEqual(response.status_code, 200, response.text)
        return response.json()

    def test_local_mlflow_backend_initializes(self):
        client = Tracking(self.settings)._client()
        self.assertIsNotNone(client.get_experiment("0"))

    def test_tracking_and_run_id_remain_available_after_restart(self):
        report = self.analyze()
        self.assertEqual(report["tracking_status"], "recorded")
        client = Tracking(self.settings)._client()
        run = client.get_run(report["run_id"])
        self.assertEqual(run.info.status, "FINISHED")
        self.assertEqual(run.data.tags["analysis_id"], report["analysis_id"])
        self.assertEqual(run.data.tags["review_status"], "pending")
        self.assertEqual(run.data.params["prompt_sha256"], PROMPT_SHA256)
        self.assertEqual(run.data.params["sha"], report["sha"])
        self.assertEqual(run.data.params["provider"], "mock")
        self.assertEqual(run.data.metrics["iterations"], 1)
        self.assertEqual(run.data.metrics["valid_citations"], 1)
        self.assertEqual(run.data.metrics["latency_ms"], report["latency_ms"])
        artifact_path = client.download_artifacts(run.info.run_id, "analysis.json", str(self.directory))
        artifact = json.loads(Path(artifact_path).read_text(encoding="utf-8"))
        self.assertEqual(artifact["evidence"], report["evidence"])
        self.assertNotIn("answer", artifact)
        self.assertNotIn(SAMPLE["question"], json.dumps(artifact, ensure_ascii=False))
        with TestClient(create_app(self.settings)) as restarted:
            response = restarted.get(f"/analyses/{report['analysis_id']}/review", headers=REVIEW_AUTH)
            persisted_report = restarted.get(f"/analyses/{report['analysis_id']}", headers=REVIEW_AUTH)
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["run_id"], run.info.run_id)
        self.assertEqual(persisted_report.json(), report)

    def test_tracking_failure_does_not_invalidate_analysis(self):
        with patch.object(Tracking, "_client", side_effect=OSError("credencial ficticia de la excepción")):
            report = self.analyze()
        self.assertEqual(report["validation_status"], "valid")
        self.assertEqual(report["tracking_status"], "failed")
        self.assertIsNone(report["run_id"])
        self.assertNotIn("credencial ficticia", json.dumps(report))

    def test_review_validation_persistence_and_mlflow_link(self):
        report = self.analyze()
        url = f"/analyses/{report['analysis_id']}/review"
        with TestClient(create_app(self.settings)) as client:
            self.assertEqual(client.put(url, json={"status": "approved"}).status_code, 401)
            self.assertEqual(client.put(url, headers=REVIEW_AUTH, json={"status": "unknown"}).status_code, 422)
            decision = {"status": "changes_requested", "notes": "Precisar el contrato."}
            reviewed = client.put(url, headers=REVIEW_AUTH, json=decision).json()
            self.assertEqual(reviewed["status"], "changes_requested")
            self.assertEqual(reviewed["mlflow_sync"], "synced")
            self.assertIsNotNone(reviewed["reviewed_at"])
        with TestClient(create_app(self.settings)) as restarted:
            self.assertEqual(restarted.get(url, headers=REVIEW_AUTH).json(), reviewed)
            original_report = restarted.get(url.removesuffix("/review"), headers=REVIEW_AUTH).json()
            self.assertEqual(original_report["review_status"], "changes_requested")
            self.assertEqual(original_report["answer"], report["answer"])
        run = Tracking(self.settings)._client().get_run(report["run_id"])
        self.assertEqual(run.data.tags["review_status"], "changes_requested")
        self.assertEqual(run.data.tags["reviewed_at"], reviewed["reviewed_at"].replace("Z", "+00:00"))
        self.assertNotIn("Precisar el contrato.", run.data.tags.values())

    def test_review_survives_mlflow_sync_failure_and_retries(self):
        report = self.analyze()
        url = f"/analyses/{report['analysis_id']}/review"
        decision = {"status": "rejected", "notes": "Contrastar con el SQL."}
        with TestClient(create_app(self.settings)) as client:
            with patch.object(Tracking, "_client", side_effect=OSError):
                result = client.put(url, headers=REVIEW_AUTH, json=decision).json()
            self.assertEqual(result["status"], "rejected")
            self.assertEqual(result["mlflow_sync"], "failed")
            retried = client.put(url, headers=REVIEW_AUTH, json=decision).json()
        self.assertEqual(retried["reviewed_at"], result["reviewed_at"])
        self.assertEqual(retried["mlflow_sync"], "synced")


class EvaluationTests(unittest.IsolatedAsyncioTestCase):
    def test_case_selection_preserves_requested_order_and_rejects_invalid_ids(self):
        cases, _ = load_dataset(CI_FIXTURE)
        selected = select_cases(cases, ["ci-routing", "ci-rules"])
        self.assertEqual([case.id for case in selected], ["ci-routing", "ci-rules"])
        for ids in ([], ["missing"], ["ci-rules", "ci-rules"]):
            with self.subTest(ids=ids), self.assertRaises(ValueError):
                select_cases(cases, ids)

    async def test_real_evaluation_checks_consent_and_size_before_launch(self):
        settings = Settings(provider="openai", model="test-model", allow_external_llm=False)
        with self.assertRaisesRegex(ValueError, "autorización"):
            await evaluate(CI_FIXTURE, settings, ["ci-rules"])
        settings.allow_external_llm = True
        for ids in (None, ["one", "two", "three", "four"]):
            with self.subTest(ids=ids), self.assertRaisesRegex(ValueError, "uno y tres"):
                await evaluate(CI_FIXTURE, settings, ids)

    @unittest.skipUnless(DATASET.is_file(), "dataset oficial ausente; requiere el almacén DVC")
    def test_dataset_is_unchanged_and_matches_dvc_pointer(self):
        cases, digest = load_dataset(DATASET)
        self.assertEqual(digest, DATASET_SHA256)
        self.assertEqual(len(cases), 12)
        self.assertTrue(all(case.review_status == "pending" for case in cases))
        metadata = DATASET.with_suffix(".jsonl.dvc").read_text(encoding="utf-8")
        self.assertIn(f"md5: {md5(DATASET.read_bytes(), usedforsecurity=False).hexdigest()}", metadata)
        self.assertIn("path: evaluation.jsonl", metadata)

    def test_ci_fixture_structure_and_git_references(self):
        cases, digest = load_dataset(CI_FIXTURE)
        self.assertEqual({case.id for case in cases}, {"ci-rules", "ci-routing"})
        self.assertNotEqual(digest, DATASET_SHA256)
        repo = Repository(ROOT, "HEAD", time.monotonic() + 12)
        for case in cases:
            self.assertEqual(case.review_status, "pending")
            sha = repo.resolve(case.source_commit)
            for citation in case.evidence:
                self.assertTrue(repo.read(sha, citation.path, citation.start_line, citation.end_line).text.strip())

    async def test_mock_evaluation_records_only_measured_metrics(self):
        temporary = tempfile.TemporaryDirectory(prefix="sc-eval-")
        self.addCleanup(temporary.cleanup)
        settings = demo_settings(Path(temporary.name))
        self.addCleanup(release_database, settings)
        source = DATASET if DATASET.is_file() and os.getenv("ARCH_TEST_USE_FIXTURE") != "1" else CI_FIXTURE
        cases, digest = load_dataset(source)
        result = await evaluate(source, settings)
        self.assertEqual(result["dataset_sha256"], digest)
        self.assertEqual(result["semantic_quality"], "pending_human_review")
        self.assertEqual(result["tracking_status"], "recorded")
        self.assertEqual(result["metrics"]["dataset_cases_valid"], len(cases))
        self.assertEqual(result["metrics"]["structured_responses"], len(cases))
        self.assertEqual(result["metrics"]["analyses_recorded"], len(cases))
        self.assertNotIn("accuracy", result["metrics"])
        self.assertNotIn("f1", result["metrics"])
        client = Tracking(settings)._client()
        summary_run = client.get_run(result["run_id"])
        self.assertEqual(summary_run.data.metrics["structured_responses"], len(cases))
        for row in result["cases"]:
            self.assertEqual(client.get_run(row["run_id"]).data.params["dataset_sha256"], digest)
