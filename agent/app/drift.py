"""Comparación de distribuciones y contratos en cohortes explícitas."""

from collections import Counter
from math import log2, sqrt

from .observability import Features


def jensen_shannon(reference: Counter, recent: Counter) -> float | None:
    left_total, right_total = sum(reference.values()), sum(recent.values())
    if not left_total or not right_total:
        return None
    divergence = 0.0
    for key in sorted(reference.keys() | recent.keys()):
        p, q = reference[key] / left_total, recent[key] / right_total
        midpoint = (p + q) / 2
        if p:
            divergence += 0.5 * p * log2(p / midpoint)
        if q:
            divergence += 0.5 * q * log2(q / midpoint)
    return min(1.0, sqrt(max(0.0, divergence)))


def _bucket(value: int, limits: tuple[int, ...]) -> str:
    lower = 0
    for upper in limits:
        if value < upper:
            return f"{lower}-{upper - 1}"
        lower = upper
    return f"{lower}+"


def _distribution(rows: list[Features], feature: str) -> tuple[Counter, int]:
    counts = Counter()
    available = 0
    for row in rows:
        value = getattr(row, feature)
        if value is None:
            continue
        available += 1
        if feature == "components":
            counts.update(set(value) or {"sin_componentes"})
        elif feature in {"question_chars", "context_chars"}:
            limits = (40, 80, 160) if feature == "question_chars" else (1, 500, 2000, 8000)
            counts[_bucket(value, limits)] += 1
        else:
            counts[value] += 1
    return counts, available


def compare_features(
    reference: list[Features], recent: list[Features], *, reference_id: str, recent_id: str,
    threshold: float, min_samples: int, source: str, scenario: str,
) -> dict:
    if not 0 < threshold <= 1 or min_samples < 2:
        raise ValueError("Umbral o mínimo de muestra fuera de rango.")
    tests = {}
    alerts = []
    for feature in ("category", "question_chars", "context_chars", "components"):
        left, n_left = _distribution(reference, feature)
        right, n_right = _distribution(recent, feature)
        enough = min(n_left, n_right) >= min_samples
        distance = jensen_shannon(left, right) if enough else None
        alert = distance is not None and distance >= threshold
        if alert:
            alerts.append(feature)
        tests[feature] = {
            "distance": distance, "status": "alert" if alert else "below_threshold" if enough else "insufficient",
            "reference_n": n_left, "recent_n": n_right,
            "reference_counts": dict(sorted(left.items())), "recent_counts": dict(sorted(right.items())),
            "new_categories": sorted(right.keys() - left.keys()) if left else [],
        }
    return {
        "source": source, "scenario": scenario, "metric": "jensen_shannon_distance_base_2",
        "reference": {"id": reference_id, "size": len(reference)},
        "recent": {"id": recent_id, "size": len(recent)},
        "threshold": threshold, "min_samples": min_samples,
        "features": tests, "alerts": alerts,
    }


def synthetic_data(threshold: float, min_samples: int, shifted: bool) -> dict:
    reference = [Features("contratos", 62, 320, ("main/service",))] * 20
    recent = (
        [Features("concurrencia", 194, 3400, ("main/repository",))] * 20
        if shifted else reference.copy()
    )
    return compare_features(
        reference, recent, reference_id="synthetic-reference-v1",
        recent_id="synthetic-shifted-v1" if shifted else "synthetic-stable-v1",
        threshold=threshold, min_samples=min_samples, source="synthetic",
        scenario="data_shift" if shifted else "no_drift",
    )


def synthetic_concept(threshold: float, min_samples: int) -> dict:
    # Contrato ficticio de una sala. El mismo conjunto de entradas y las mismas
    # características se comparan bajo dos políticas explícitas.
    elapsed = list(range(15, 115, 5))
    rows = [Features("contratos", 70, 320, ("synthetic/room_booking",)) for _ in elapsed]
    pairs = [
        {
            "id": f"room-{minutes}", "minutes_after_start": minutes,
            "expected_before": "liberar_reserva" if minutes >= 30 else "mantener_reserva",
            "expected_after": "liberar_reserva" if minutes >= 60 else "mantener_reserva",
        }
        for minutes in elapsed
    ]
    changed = [pair["id"] for pair in pairs if pair["expected_before"] != pair["expected_after"]]
    data = compare_features(
        rows, rows, reference_id="synthetic-room-policy-30m", recent_id="synthetic-room-policy-60m",
        threshold=threshold, min_samples=min_samples, source="synthetic", scenario="concept_change_inputs",
    )
    return {
        "source": "synthetic", "scenario": "concept_change",
        "reference": data["reference"], "recent": data["recent"],
        "contract": {
            "question": "Sin registro de llegada, ¿debe liberarse la reserva de una sala tras N minutos?",
            "before": "Liberar a partir de 30 minutos.", "after": "Liberar a partir de 60 minutos.",
        },
        "paired_labels": pairs, "changed_case_ids": changed,
        "changed_count": len(changed), "paired_sample_size": len(pairs),
        "threshold": threshold, "min_samples": min_samples, "input_drift": data,
        "alerts": ["synthetic_expected_labels_changed"] if changed else [],
        "semantic_change_in_fixture": bool(changed),
        "provider_model_regression": None, "prompt_change": None, "real_concept_drift": None,
    }
