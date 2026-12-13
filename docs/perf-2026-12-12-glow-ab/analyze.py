"""Aggregate marked runs; trace/untraced results are always separate."""
import json
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent
groups = defaultdict(list)
stage = None
first_sample = False
rejected = defaultdict(int)
events = []
pending = None
for line in (ROOT / "plasma-perf.jsonl").read_text(encoding="utf-8-sig").splitlines():
    try:
        e = json.loads(line)
    except (ValueError, TypeError):
        continue
    if e.get("event") == "test_marker" and e.get("kind") == "run_start":
        if pending is not None:
            rejected["incomplete_runs"] += 1
        pending = [e]
    elif pending is not None:
        pending.append(e)
        if e.get("event") == "test_marker" and e.get("kind") == "run_end":
            if e.get("phase") == "complete" and e.get("runId") == pending[0]["runId"]:
                events.extend(pending)
            else:
                rejected["incomplete_runs"] += 1
            pending = None

for e in events:
    if e.get("event") == "test_marker":
        if e.get("kind") == "phase_start":
            stage = e
            first_sample = True
        elif e.get("kind") in ("phase_end", "run_end"):
            stage = None
        continue
    if stage is None or e.get("event") != "perf_sample":
        continue
    if first_sample:
        first_sample = False
        rejected["first_window_after_marker"] += 1
        continue
    expected = dict(glowOff=stage["configuration"] == "no_glow_fixed4",
                    gradientOff=False, fixedArcCount=True, deformationOff=False)
    renderer = "TEXTURED_RIBBON" if stage["configuration"] == "textured_fixed4" else "LEGACY_STROKES"
    renderer = {"full_ribbon_fixed4": "FULL_RIBBON", "trimmed_fixed4": "TRIMMED_GLOW",
                "simple_fixed4": "TEXTURED_RIBBON"}.get(stage["configuration"], renderer)
    if e["schemaVersion"] == 3:
        expected["simpleCore"] = stage["configuration"] == "simple_fixed4"
    elif stage["configuration"] in ("simple_fixed4", "trimmed_fixed4", "full_ribbon_fixed4"):
        raise ValueError("Requires v3")
    if e["schemaVersion"] in (2, 3):
        expected["renderer"] = renderer
    elif e["schemaVersion"] != 1 or renderer != "LEGACY_STROKES":
        raise ValueError("Unsupported schema or renderer")
    if e["config"] != expected:
        raise RuntimeError(f"Wrong config for {stage['runId']}: {e['config']}")
    phase = stage["phase"]
    stable = phase != "far_move"
    count = 0 if phase == "idle" else 4
    valid = (not e["transitionWindow"] and e["ordinaryArcs"] == 40
             and e["activeEnhancedArcs"] == count and e["detachedArcs"] == 0
             and not e["arcCountChanged"] and not e["returningSeen"])
    if stable:
        valid = valid and not e["positionChanged"]
        target = 0 if phase == "idle" else 32 if phase == "near_hold" else 190.1
        valid = valid and abs(e["minDistanceDp"] - target) < 1 and abs(e["maxDistanceDp"] - target) < 1
        valid = valid and e["isDragging"] == (phase != "idle")
    else:
        valid = valid and e["positionChanged"] and e["isDragging"]
    if not valid:
        rejected["state_or_count_or_transition"] += 1
        continue
    key = (stage["configuration"], stage["repeat"], stage["traced"], phase)
    groups[key].append(e)


def summarize(key, samples):
    ms = sum(s["windowMs"] for s in samples)
    intervals = sum(s["intervalCount"] for s in samples)
    return dict(configuration=key[0], repeat=key[1], traced=key[2], phase=key[3],
                windows=len(samples), durationSec=ms / 1000, intervals=intervals,
                fps=intervals * 1000 / ms, meanMs=ms / intervals,
                p95WindowMinMs=min(s["p95CallbackMs"] for s in samples),
                p95WindowMaxMs=max(s["p95CallbackMs"] for s in samples),
                maxMs=max(s["maxCallbackMs"] for s in samples),
                distanceMinDp=min(s["minDistanceDp"] for s in samples),
                distanceMaxDp=max(s["maxDistanceDp"] for s in samples),
                ratioMin=min(s["minDistanceDp"] / s["sphereRadiusDp"] for s in samples),
                ratioMax=max(s["maxDistanceDp"] / s["sphereRadiusDp"] for s in samples),
                ordinaryMin=min(s["ordinaryArcs"] for s in samples),
                ordinaryMax=max(s["ordinaryArcs"] for s in samples),
                enhancedMin=min(s["activeEnhancedArcs"] for s in samples),
                enhancedMax=max(s["activeEnhancedArcs"] for s in samples),
                detachedMax=max(s["detachedArcs"] for s in samples))


rows = [summarize(k, v) for k, v in sorted(groups.items())]
combined = defaultdict(list)
for (configuration, repeat, traced, phase), samples in groups.items():
    # Traces r1/r2 used different capture buffers; retain them only per run.
    if not traced:
        combined[(configuration, "all", traced, phase)].extend(samples)
totals = [summarize(k, v) for k, v in sorted(combined.items())]
result = dict(perRun=rows, combined=totals, rejected=dict(rejected))
(ROOT / "summary.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
for r in rows:
    print(f"{r['configuration']:19} r{r['repeat']} trace={r['traced']} {r['phase']:20} "
          f"n={r['windows']} sec={r['durationSec']:.2f} fps={r['fps']:.2f} mean={r['meanMs']:.2f} "
          f"p95={r['p95WindowMinMs']:.2f}..{r['p95WindowMaxMs']:.2f} max={r['maxMs']:.2f}")
