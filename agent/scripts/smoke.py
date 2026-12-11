"""Valida desde el host la API, el tracking y la persistencia del Compose."""

import argparse
import json
import os
import time
from pathlib import Path
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

SHA = "42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd"
PATH = "Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java"
REVIEW = {"status": "changes_requested", "notes": "Verificación técnica del Compose."}


def require(condition, reason):
    if not condition:
        raise RuntimeError(reason)


def wait_for_health(base):
    deadline = time.monotonic() + 45
    while True:
        try:
            with urlopen(base + "/health", timeout=3):
                return
        except (URLError, TimeoutError, ConnectionError):
            if time.monotonic() >= deadline:
                raise RuntimeError(f"Sin respuesta saludable en {base}.") from None
            time.sleep(1)


def request(base, path, *, body=None, method=None, token=None):
    headers = {"Accept": "application/json"}
    if body is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = json.dumps(body).encode("utf-8") if body is not None else None
    with urlopen(Request(base + path, data=data, headers=headers, method=method), timeout=60) as reply:
        return json.load(reply)


def check_services(api, mlflow):
    wait_for_health(mlflow)
    wait_for_health(api)
    require(request(api, "/health") == {"status": "ok", "provider": "mock"}, "El proveedor debe ser mock.")


def check_persisted(api, mlflow, token, snapshot):
    analysis_id, run_id = snapshot["analysis_id"], snapshot["run_id"]
    report = request(api, f"/analyses/{analysis_id}", token=token)
    require(report["run_id"] == run_id and report["evidence"] == snapshot["evidence"], "Informe distinto en SQLite.")
    review = request(api, f"/analyses/{analysis_id}/review", token=token)
    require(review == snapshot["review"], "La decisión de revisión cambió.")
    require(report["review_status"] == REVIEW["status"], "El informe no refleja la decisión.")

    query = urlencode({"run_id": run_id})
    run = request(mlflow, "/api/2.0/mlflow/runs/get?" + query)["run"]
    params = {item["key"]: item["value"] for item in run["data"]["params"]}
    metrics = {item["key"]: item["value"] for item in run["data"]["metrics"]}
    tags = {item["key"]: item["value"] for item in run["data"]["tags"]}
    require(run["info"]["status"] == "FINISHED", "El run no terminó correctamente.")
    require(run["info"]["artifact_uri"].startswith("mlflow-artifacts:/"), "Los artefactos deben usar el servidor.")
    require(params["sha"] == SHA and params["provider"] == "mock", "Parámetros MLflow inesperados.")
    require(tags.get("review_status") == REVIEW["status"], "MLflow no refleja la revisión.")
    require(metrics["latency_ms"] == snapshot["latency_ms"], "La latencia registrada no coincide.")
    require(metrics["valid_citations"] >= 1, "Falta el contador de evidencia Git.")
    artifacts = request(mlflow, "/api/2.0/mlflow/artifacts/list?" + query)
    require(any(item["path"] == "analysis.json" for item in artifacts["files"]), "Falta analysis.json.")

    filters = urlencode({"provider": "mock", "sha": SHA})
    summary = request(api, "/metrics/summary?" + filters)
    require(summary["sample_size"] >= 1, "El resumen no recuperó análisis.")
    require(any(group["metrics"]["reviews"]["changes_requested"] for group in summary["groups"]),
            "El resumen no recuperó la revisión.")
    print(json.dumps({
        "analysis_id": analysis_id, "run_id": run_id, "sha": SHA, "provider": "mock",
        "evidence_path": PATH, "evidence_start_line": snapshot["evidence"][0]["start_line"],
        "analysis_latency_ms": metrics["latency_ms"], "summary_sample_size": summary["sample_size"],
        "review_status": review["status"], "artifact": "analysis.json",
    }))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("create", "verify"))
    parser.add_argument("--state", required=True, type=Path)
    parser.add_argument("--api", default="http://127.0.0.1:" + os.getenv("ARCH_API_PORT", "8000"))
    parser.add_argument("--mlflow", default="http://127.0.0.1:" + os.getenv("ARCH_MLFLOW_PORT", "5000"))
    args = parser.parse_args()
    token = os.getenv("ARCH_REVIEW_TOKEN")
    require(token, "Configura el token local ARCH_REVIEW_TOKEN.")
    api, mlflow = args.api.rstrip("/"), args.mlflow.rstrip("/")
    check_services(api, mlflow)
    if args.mode == "create":
        require(not args.state.exists(), "Usa un archivo de estado nuevo para la demostración.")
        report = request(api, "/analyze", body={
            "question": "¿Dónde aparece MatriculaCommandService?", "revision": SHA, "category": "arquitectura",
        })
        require(report["sha"] == SHA and report["provider"] == "mock", "Revisión o proveedor inesperados.")
        require(report["tracking_status"] == "recorded" and report["run_id"], "El registro en MLflow falló.")
        require(report["validation_status"] == "valid" and any(
            citation["sha"] == SHA and citation["path"] == PATH for citation in report["evidence"]
        ), "No se recuperó la cita Git esperada.")
        review = request(api, f"/analyses/{report['analysis_id']}/review",
                         method="PUT", body=REVIEW, token=token)
        require(review["mlflow_sync"] == "synced" and review["reviewed_at"], "Falló la revisión persistente.")
        snapshot = {key: report[key] for key in ("analysis_id", "run_id", "evidence", "latency_ms")}
        snapshot["review"] = review
        check_persisted(api, mlflow, token, snapshot)
        args.state.write_text(json.dumps(snapshot, ensure_ascii=False), encoding="utf-8")
    else:
        snapshot = json.loads(args.state.read_text(encoding="utf-8"))
        check_persisted(api, mlflow, token, snapshot)


if __name__ == "__main__":
    main()
