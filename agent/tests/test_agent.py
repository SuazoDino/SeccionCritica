import asyncio
import json
import time
import unittest
from pathlib import Path
from unittest.mock import patch

import httpx
from fastapi.testclient import TestClient

from app.config import Settings
from app.git_tools import GitError, InvalidRevision, Repository
from app.llm import MockProvider, OpenAICompatibleProvider, ProviderDecision, ProviderError
from app.main import create_app
from app.schemas import Compare, Design, Draft, Search, Statement
from app.validation import validate

ROOT = Path(__file__).resolve().parents[2]
BASE = "42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd"
CONTENTION_FIX = "1b4be6af8631d990deb2a0791a86aa120d4bb56c"
REFACTOR = "88604fbbd23920e4f44c41369dff468597256df9"
COMMAND = "Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java"


class GitEvidenceTests(unittest.TestCase):
    def setUp(self):
        self.repo = Repository(ROOT, "HEAD", time.monotonic() + 12)
        self.sha = self.repo.resolve(BASE)

    def test_read_from_git(self):
        snippet = self.repo.read(self.sha, COMMAND, 66, 74)
        self.assertEqual(snippet.citation.sha, BASE)
        self.assertEqual(len(snippet.text.splitlines()), 9)
        self.assertIn("@Transactional(timeout = 10)", snippet.text)
        self.assertIn("secciones.bloquear", snippet.text)

    def test_reject_paths_outside_scope(self):
        for path in (
            "../.git/config", ".env", "C:/Secrets.java",
            "Prototipo/src/main/resources/application.properties",
            COMMAND.replace("/service/", "/service/../service/"),
            COMMAND.replace("/", "\\"),
            COMMAND.replace("MatriculaCommandService", "ApiKey"),
            "agent/datasets/evaluation.jsonl",
        ):
            with self.subTest(path=path), self.assertRaises(GitError):
                self.repo.read(self.sha, path, 1, 2)

    def test_reject_bad_revision_and_ranges(self):
        for revision in ("--all", "HEAD^", "ffed0ffed0ffed0ffed0ffed0ffed0ffed0ffed0"):
            with self.subTest(revision=revision), self.assertRaises(InvalidRevision):
                self.repo.resolve(revision)
        restricted = Repository(ROOT, CONTENTION_FIX, time.monotonic() + 8)
        with self.assertRaises(InvalidRevision):
            restricted.resolve(BASE)
        for start, end in ((0, 1), (2, 1), (1, 41), (900, 900)):
            with self.subTest(start=start, end=end), self.assertRaises(GitError):
                self.repo.read(self.sha, COMMAND, start, end)

    def test_history_compare_and_design_use_repo_sources(self):
        history = self.repo.history(self.sha, COMMAND)
        self.assertIn(REFACTOR, history.message)
        comparison = self.repo.execute(
            self.sha, Compare(tool="compare", path=COMMAND, other_revision=CONTENTION_FIX),
        )
        self.assertEqual({cite.citation.sha for cite in comparison.snippets}, {self.sha, CONTENTION_FIX})
        for topic in ("dependencies", "contracts"):
            evidence = self.repo.execute(self.sha, Design(tool="design", topic=topic))
            self.assertTrue(evidence.snippets)
            self.assertTrue(all(item.citation.sha == BASE for item in evidence.snippets))

    def test_validate_cites_at_each_snapshot_and_discard_invented_id(self):
        other = self.repo.resolve(CONTENTION_FIX)
        observed = {
            1: self.repo.read(self.sha, COMMAND, 66, 74),
            2: self.repo.read(other, COMMAND, 67, 75),
        }
        facts = [
            Statement(text="Comportamiento vigente.", evidence_ids=[1]),
            Statement(text="Comparación histórica.", evidence_ids=[1, 2]),
            Statement(text="Afirmación con ID inventado.", evidence_ids=[999]),
        ]
        draft, evidence, status = validate(self.repo, Draft(facts=facts), observed)
        self.assertEqual(status, "invalid_citations")
        self.assertEqual(draft.facts, facts[:2])
        self.assertEqual([item.sha for item in evidence], [BASE, CONTENTION_FIX])


class AlwaysSearch(MockProvider):
    async def decide(self, question, sha, observations):
        return Search(tool="search", symbol="MatriculaCommandService")


class BrokenProvider(MockProvider):
    async def decide(self, question, sha, observations):
        raise ProviderError("El proveedor devolvió una acción inválida.")


class SlowProvider(MockProvider):
    async def decide(self, question, sha, observations):
        await asyncio.sleep(20)
        return Search(tool="search", symbol="MatriculaCommandService")


class ReportingProvider(MockProvider):
    async def decide(self, question, sha, observations):
        action = await super().decide(question, sha, observations)
        return ProviderDecision(action, {"total_tokens": 12} if observations else {})


class ApiTests(unittest.TestCase):
    def analyze(self, question, provider=None, **options):
        settings = Settings(repo=ROOT, provider="mock", **options)
        with TestClient(create_app(settings, provider)) as client:
            response = client.post("/analyze", json={"question": question, "revision": BASE})
        self.assertEqual(response.status_code, 200, response.text)
        return response.json()

    def test_health_and_invalid_request(self):
        with TestClient(create_app(Settings(repo=ROOT, provider="mock"))) as client:
            self.assertEqual(client.get("/health").json(), {"status": "ok", "provider": "mock"})
            for revision in ("--show-prefix", "HEAD:./.env", "ffed0ffed0ffed0ffed0ffed0ffed0ffed0ffed0"):
                result = client.post("/analyze", json={"question": "Consulta", "revision": revision})
                self.assertEqual(result.status_code, 422)

    def test_mock_end_to_end(self):
        result = self.analyze("¿Dónde aparece MatriculaCommandService?")
        self.assertEqual(result["provider"], "mock")
        self.assertEqual(result["termination"], "completed")
        self.assertEqual(result["validation_status"], "valid")
        self.assertEqual(result["review_status"], "pending")
        self.assertEqual(result["sha"], BASE)
        self.assertEqual(result["evidence"][0]["path"], COMMAND)
        self.assertIn("MatriculaCommandService", result["answer"])
        self.assertEqual(result["token_usage"], {})
        self.assertGreater(result["latency_ms"], 0)
        self.assertTrue(result["analysis_id"])

    def test_provider_token_coverage_for_search_and_finish(self):
        result = self.analyze("¿Dónde aparece MatriculaCommandService?", ReportingProvider())
        self.assertEqual(result["provider_calls"], 2)
        self.assertEqual(result["usage_reported_calls"], 1)
        self.assertEqual(result["token_usage"], {"total_tokens": 12})

    def test_iteration_limit(self):
        result = self.analyze("Consulta", AlwaysSearch(), max_iterations=1)
        self.assertEqual(result["termination"], "iteration_limit")
        self.assertEqual(result["validation_status"], "incomplete")
        self.assertFalse(result["evidence"])

    def test_insufficient_evidence(self):
        result = self.analyze("¿Dónde aparece SimboloInventadoArqueologia?")
        self.assertEqual(result["validation_status"], "insufficient_evidence")
        self.assertFalse(result["evidence"])
        self.assertFalse(result["facts"])

    def test_provider_failure_returns_controlled_result(self):
        result = self.analyze("Consulta", BrokenProvider())
        self.assertEqual(result["termination"], "provider_error")
        self.assertEqual(result["validation_status"], "incomplete")

    def test_provider_deadline(self):
        result = self.analyze("Consulta", SlowProvider(), provider_timeout_seconds=0.05)
        self.assertEqual(result["termination"], "provider_error")
        self.assertIn("Tiempo del proveedor agotado.", result["warnings"])

    def test_total_deadline(self):
        result = self.analyze("Consulta", SlowProvider(), timeout_seconds=1)
        self.assertEqual(result["termination"], "timeout")
        self.assertEqual(result["validation_status"], "incomplete")


class OpenAIAdapterTests(unittest.IsolatedAsyncioTestCase):
    async def test_provider_refuses_network_without_authorization(self):
        settings = Settings(provider="openai", model="test-model", allow_external_llm=False)
        with patch("app.llm.httpx.AsyncClient") as client:
            with self.assertRaisesRegex(ProviderError, "autorización explícita"):
                await OpenAICompatibleProvider(settings).decide("Consulta", BASE, [])
        client.assert_not_called()

    async def test_http_usage_and_output_limit_are_preserved(self):
        settings = Settings(
            provider="openai", model="test-model", api_key=None,
            allow_external_llm=True, provider_max_output_tokens=512,
        )

        def response(request):
            self.assertEqual(json.loads(request.content)["max_tokens"], 512)
            return httpx.Response(200, json={
                "choices": [{"message": {"content": '{"tool":"search","symbol":"MatriculaService"}'}}],
                "usage": {"total_tokens": 120, "prompt_tokens": 100, "completion_tokens": "20"},
            })

        client = httpx.AsyncClient(transport=httpx.MockTransport(response))
        with patch("app.llm.httpx.AsyncClient", return_value=client):
            decision = await OpenAICompatibleProvider(settings).decide("Consulta", BASE, [])
        self.assertEqual(decision.action.tool, "search")
        self.assertEqual(decision.usage, {"total_tokens": 120, "prompt_tokens": 100})

    async def test_malformed_decision_from_http_is_controlled(self):
        settings = Settings(provider="openai", model="test-model", api_key=None, allow_external_llm=True)
        test_request = []

        def response(request):
            test_request.append(request)
            return httpx.Response(200, json={"choices": [{"message": {"content": '{"tool":"exec"}'}}]})

        client = httpx.AsyncClient(transport=httpx.MockTransport(response))
        with patch("app.llm.httpx.AsyncClient", return_value=client):
            with self.assertRaisesRegex(ProviderError, "acción inválida"):
                await OpenAICompatibleProvider(settings).decide("Consulta", BASE, [])
        self.assertEqual(len(test_request), 1)
        self.assertEqual(str(test_request[0].url), str(settings.api_url))
