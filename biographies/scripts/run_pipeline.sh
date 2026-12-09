#!/bin/bash
# Cognitive extraction pipeline — convergence loop.
#
# Usage:
#   ./run_pipeline.sh <biography.md> [engram-dir] [--mode fixed-point|selective] [--max-passes N]
#
# Engram directory layout (biographies/<subject>/):
#   biography.md           — source text
#   engram.json            — consolidated engram (output)
#   aliases.yaml           — per-engram config
#   edge-corrections.yaml  — per-engram edge fixes
#   verify_schema.yaml     — per-engram verification schema
#   corpus/                — extraction intermediates
#     passages.json        — chunked passages
#     enriched.json        — cognitively enriched data
#     structure.json       — extracted graph structure
#
# The pipeline converges: after entity synthesis (Phase 2b) produces new
# memories, those go through structural extraction and enrichment. The loop
# terminates when no new memories are generated or max passes is reached.
#
# Post-convergence repair:
#   Step 7.5: Dangling edge resolution (name matching + entity back-fill)
#   Step 7.6: Co-location gap closure (passage-level connectivity repair)

set -euo pipefail

SOURCE="${1:?Usage: $0 <source.md> [output-dir] [--mode MODE] [--max-passes N]}"
OUTDIR="${2:-./output}"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
VENV="${SCRIPT_DIR}/.venv/bin/python3"

MODE="fixed-point"
MAX_PASSES=5
LIMIT=0
RESTART_FROM=""
RETRY_FAILED=false

shift 2 2>/dev/null || shift $# 2>/dev/null
while [[ $# -gt 0 ]]; do
    case "$1" in
        --mode) MODE="$2"; shift 2;;
        --max-passes) MAX_PASSES="$2"; shift 2;;
        --limit) LIMIT="$2"; shift 2;;
        --schema) SCHEMA_PATH="$2"; shift 2;;
        --restart-from) RESTART_FROM="$2"; shift 2;;
        --retry-failed) RETRY_FAILED=true; shift;;
        *) shift;;
    esac
done

LIMIT_FLAG=""
if [ "$LIMIT" -gt 0 ]; then
    LIMIT_FLAG="--limit $LIMIT"
fi

if [ ! -f "$VENV" ]; then
    echo "Error: venv not found at $VENV"
    echo "Run: python3 -m venv ${SCRIPT_DIR}/.venv && ${SCRIPT_DIR}/.venv/bin/pip install -r ${SCRIPT_DIR}/requirements.txt"
    exit 1
fi

mkdir -p "$OUTDIR"
CORPUS="$OUTDIR/corpus"
mkdir -p "$CORPUS"
MANIFEST="$CORPUS/manifest.json"

# Schema discovery: explicit > output-dir > docs fallback
if [ -z "${SCHEMA_PATH:-}" ]; then
    if [ -f "$OUTDIR/verify_schema.yaml" ]; then
        SCHEMA_PATH="$OUTDIR/verify_schema.yaml"
    else
        SCHEMA_PATH="$SCRIPT_DIR/../docs/verify_schema.yaml"
    fi
fi

# Read subject name from schema
SUBJECT=$($VENV -c "
import yaml, sys
with open('$SCHEMA_PATH') as f:
    schema = yaml.safe_load(f)
print(schema.get('converter', {}).get('subject_name', ''))
")
if [ -z "$SUBJECT" ]; then
    echo "Error: converter.subject_name not found in $SCHEMA_PATH"
    exit 1
fi

echo "=== Cognitive Extraction Pipeline ==="
echo "Source: $SOURCE"
echo "Output: $OUTDIR"
echo "Schema: $SCHEMA_PATH"
echo "Subject: $SUBJECT"
echo "Mode: $MODE"
echo "Max passes: $MAX_PASSES"
if [ "$LIMIT" -gt 0 ]; then echo "Passage limit: $LIMIT"; fi
echo ""

PIPELINE_START_SECONDS=$SECONDS

# --- Emit pipeline_start event ---
$VENV -c "
import sys; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_events import PipelineEventEmitter
e = PipelineEventEmitter('$CORPUS')
e.pipeline_start('$SOURCE', '$OUTDIR', '$MODE', $MAX_PASSES)
e.close()
"

# --- Handle --restart-from ---
if [ -n "$RESTART_FROM" ] && [ -f "$MANIFEST" ]; then
    echo "Restarting from step: $RESTART_FROM"
    $VENV -c "
import sys; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_state import PipelineManifest
m = PipelineManifest('$MANIFEST')
p = m.data['passes'][-1]
steps = p.get('steps_complete', [])
if '$RESTART_FROM' in steps:
    idx = steps.index('$RESTART_FROM')
    p['steps_complete'] = steps[:idx]
    p['status'] = 'in_progress'
    p['current_step'] = None
    m.save()
    print('Cleared steps from $RESTART_FROM onward. Keeping: ' + str(steps[:idx]))
else:
    print('Step $RESTART_FROM not found in completed steps: ' + str(steps))
    sys.exit(1)
"
    if [ $? -ne 0 ]; then exit 1; fi
    echo ""
fi

# --- Handle --retry-failed ---
if [ "$RETRY_FAILED" = true ] && [ -f "$MANIFEST" ]; then
    echo "Retrying failed items from previous run..."
    $VENV -c "
import sys, json; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_state import PipelineManifest
m = PipelineManifest('$MANIFEST')
errors = m.get_error_items()
skipped = m.get_skipped_items()
failed_steps = set(item['step'] for item in errors + skipped)
print('Failed items: ' + str(len(errors)) + ' errors, ' + str(len(skipped)) + ' skipped')
for item in errors + skipped:
    print('  ' + item['step'] + ': ' + item['item_id'])
if failed_steps:
    p = m.data['passes'][-1]
    steps = p.get('steps_complete', [])
    cleared = [s for s in steps if s in failed_steps]
    p['steps_complete'] = [s for s in steps if s not in failed_steps]
    p['status'] = 'in_progress'
    p['current_step'] = None
    m.save()
    print('Cleared steps for re-run: ' + str(cleared))
"
    if [ $? -ne 0 ]; then exit 1; fi
    echo ""
fi

# --- Helper: check if a step is complete in the manifest ---
step_done() {
    if [ ! -f "$MANIFEST" ]; then return 1; fi
    $VENV -c "
import json, sys
m = json.load(open('$MANIFEST'))
passes = m.get('passes', [])
if not passes: sys.exit(1)
p = passes[-1]
sys.exit(0 if '$1' in p.get('steps_complete', []) else 1)
"
}

is_converged() {
    if [ ! -f "$MANIFEST" ]; then return 1; fi
    $VENV -c "
import json, sys
m = json.load(open('$MANIFEST'))
sys.exit(0 if m.get('converged') else 1)
"
}

current_pass() {
    if [ ! -f "$MANIFEST" ]; then echo "0"; return; fi
    $VENV -c "
import json
m = json.load(open('$MANIFEST'))
passes = m.get('passes', [])
print(passes[-1]['pass'] if passes else 0)
"
}

last_pass_status() {
    if [ ! -f "$MANIFEST" ]; then echo "none"; return; fi
    $VENV -c "
import json
m = json.load(open('$MANIFEST'))
passes = m.get('passes', [])
print(passes[-1]['status'] if passes else 'none')
"
}

# --- Initialize manifest for pass 1 if needed ---
PASS=$(current_pass)
if [ "$PASS" = "0" ]; then
    $VENV -c "
import sys; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_state import PipelineManifest
m = PipelineManifest('$MANIFEST', mode='$MODE', max_passes=$MAX_PASSES)
m.start_pass(1)
"
    PASS=1
fi

# --- Check for convergence from prior run ---
if is_converged; then
    echo "Pipeline already converged. Skipping to post-convergence."
    PASS=999
fi

# ===================== PASS 1 =====================
if [ "$PASS" = "1" ]; then
    echo "=== Pass 1: Initial Extraction ==="

    if ! step_done "chunk"; then
        echo "--- Step 1: Chunk ---"
        $VENV "$SCRIPT_DIR/chunk.py" "$SOURCE" -o "$CORPUS/passages.json"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('chunk')"
        echo ""
    fi

    if ! step_done "nlp_extract"; then
        echo "--- Step 2: NLP Baseline ---"
        $VENV "$SCRIPT_DIR/nlp_extract.py" "$CORPUS/passages.json" -o "$CORPUS/nlp-baseline.json"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('nlp_extract')"
        echo ""
    fi

    if ! step_done "gap_sweep"; then
        echo "--- Step 3: LLM Gap Sweep ---"
        $VENV "$SCRIPT_DIR/llm_gap_sweep.py" "$CORPUS/passages.json" "$CORPUS/nlp-baseline.json" -o "$CORPUS/gap-sweep.json"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('gap_sweep')"
        echo ""
    fi

    if ! step_done "extract_structure"; then
        echo "--- Step 4: Structural Extraction ---"
        $VENV "$SCRIPT_DIR/extract_structure.py" "$CORPUS/passages.json" "$CORPUS/nlp-baseline.json" --gaps "$CORPUS/gap-sweep.json" -o "$CORPUS/structure.json" --events-dir "$CORPUS" $LIMIT_FLAG
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('extract_structure')"
        echo ""
    fi

    if ! step_done "enrich_cognitive"; then
        echo "--- Step 5a: Passage-Level Enrichment ---"
        $VENV "$SCRIPT_DIR/enrich_cognitive.py" "$CORPUS/passages.json" "$CORPUS/structure.json" -o "$CORPUS/enriched.json" --pass-num 1 --events-dir "$CORPUS"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('enrich_cognitive')"
        echo ""
    fi

    if ! step_done "enrich_entity"; then
        echo "--- Step 5b: Entity-Level Synthesis ---"
        $VENV "$SCRIPT_DIR/enrich_entity.py" "$CORPUS/enriched.json" "$CORPUS/structure.json" --pass-num 1 --mode "$MODE" 2>&1 | tee /tmp/enrich_entity_output.txt; test ${PIPESTATUS[0]} -eq 0
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('enrich_entity')"
        echo ""
    fi

    if ! step_done "backfill"; then
        echo "--- Step 5c: Backfill Enrichment ---"
        $VENV "$SCRIPT_DIR/enrich_cognitive.py" --backfill "$CORPUS/enriched.json" --pass-num 1
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('backfill')"
        echo ""
    fi

    # Complete pass 1
    NEW_MEMS=$(grep -o 'NEW_MEMORIES=[0-9]*' /tmp/enrich_entity_output.txt 2>/dev/null | head -1 | cut -d= -f2 || echo "0")
    $VENV -c "
import sys; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_state import PipelineManifest
m = PipelineManifest('$MANIFEST')
m.complete_pass(new_memories=${NEW_MEMS:-0}, new_entities=0, new_edges=0)
"
    echo "Pass 1 complete. New memories: ${NEW_MEMS:-0}"
fi

# ===================== CONVERGENCE LOOP =====================
PASS=$(current_pass)
STATUS=$(last_pass_status)

# If pass 1 just completed, start at pass 2
if [ "$PASS" = "1" ] && [ "$STATUS" = "complete" ]; then
    PASS=2
fi

# If resuming an in-progress pass, stay on that pass
if [ "$STATUS" = "in_progress" ]; then
    true  # PASS is already correct from current_pass()
fi

while [ "$PASS" -le "$MAX_PASSES" ]; do
    if is_converged; then break; fi

    echo ""
    echo "=== Convergence Pass $PASS ==="

    # Start new pass if needed
    CURRENT=$(current_pass)
    STATUS=$(last_pass_status)
    if [ "$CURRENT" -lt "$PASS" ] || ([ "$CURRENT" = "$PASS" ] && [ "$STATUS" = "complete" ]); then
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.start_pass($PASS)"
    fi

    if ! step_done "convergence_extract"; then
        echo "--- Convergence Extraction ---"
        $VENV "$SCRIPT_DIR/extract_structure.py" --convergence "$CORPUS/enriched.json" --structure-base "$CORPUS/structure.json" -o "$CORPUS/structure.json" --pass-num "$PASS"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('convergence_extract')"
        echo ""
    fi

    if ! step_done "backfill_enrich"; then
        echo "--- Backfill Enrichment ---"
        $VENV "$SCRIPT_DIR/enrich_cognitive.py" --backfill "$CORPUS/enriched.json" --pass-num "$PASS"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('backfill_enrich')"
        echo ""
    fi

    if ! step_done "incremental_entity"; then
        echo "--- Incremental Entity Synthesis ---"
        $VENV "$SCRIPT_DIR/enrich_entity.py" "$CORPUS/enriched.json" "$CORPUS/structure.json" --incremental --pass-num "$PASS" --mode "$MODE" 2>&1 | tee /tmp/enrich_entity_output.txt; test ${PIPESTATUS[0]} -eq 0
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('incremental_entity')"
        echo ""
    fi

    if ! step_done "backfill_new"; then
        echo "--- Backfill New Memories ---"
        $VENV "$SCRIPT_DIR/enrich_cognitive.py" --backfill "$CORPUS/enriched.json" --pass-num "$PASS"
        $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.complete_step('backfill_new')"
        echo ""
    fi

    # Complete pass, check convergence
    NEW_MEMS=$(grep -o 'NEW_MEMORIES=[0-9]*' /tmp/enrich_entity_output.txt 2>/dev/null | head -1 | cut -d= -f2 || echo "0")

    $VENV -c "
import sys; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_state import PipelineManifest
m = PipelineManifest('$MANIFEST')
m.complete_pass(new_memories=${NEW_MEMS:-0}, new_entities=0, new_edges=0)
if ${NEW_MEMS:-0} == 0:
    m.mark_converged()
"

    echo "Pass $PASS complete. New memories: ${NEW_MEMS:-0}"

    if [ "${NEW_MEMS:-0}" = "0" ]; then
        echo "Converged — no new memories generated."
        break
    fi

    PASS=$((PASS + 1))
done

if [ "$PASS" -gt "$MAX_PASSES" ] && ! is_converged; then
    echo "Safety stop — max passes ($MAX_PASSES) reached."
    $VENV -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); from pipeline_state import PipelineManifest; m = PipelineManifest('$MANIFEST'); m.mark_converged()"
fi

# ===================== POST-CONVERGENCE =====================
echo ""
echo "--- Step 5d: Personality Profile Extraction ---"
$VENV "$SCRIPT_DIR/extract_personality.py" "$CORPUS/enriched.json" "$CORPUS/structure.json" \
    --schema "$SCRIPT_DIR/../schemas/personality-vocab.json" \
    --subject "$SUBJECT"
echo ""

echo "--- Step 5e: Subject Profile Extraction ---"
$VENV "$SCRIPT_DIR/extract_subject_profile.py" "$CORPUS/enriched.json" \
    -o "$CORPUS/enriched.json"
echo ""

echo "--- Step 6: Reference Overlay ---"
$VENV "$SCRIPT_DIR/generate_overlay.py" "$CORPUS/structure.json" "$CORPUS/passages.json" -o "$CORPUS/reference-overlay.json" --subject "$SUBJECT"
echo ""

echo "--- Step 6.5: Trajectory Synthesis ---"
$VENV "$SCRIPT_DIR/synthesize_trajectories.py" "$CORPUS/enriched.json" \
    -o "$CORPUS/trajectories.json"
echo ""

echo "--- Step 7: Assemble Engram ---"
$VENV "$SCRIPT_DIR/assemble_engram.py" "$CORPUS/enriched.json" "$CORPUS/nlp-baseline.json" -o "$OUTDIR/engram.json" -r "$CORPUS/coverage-report.json" --llm-dedup
echo ""

echo "--- Step 7.5: Dangling Edge Resolution ---"
$VENV "$SCRIPT_DIR/dangling_resolution.py" "$OUTDIR/engram.json" "$CORPUS/passages.json" \
    --report "dangling-resolution-report.json"
echo ""

echo "--- Step 7.6: Co-location Gap Closure ---"
$VENV "$SCRIPT_DIR/orphan_closure.py" "$OUTDIR/engram.json" "$CORPUS/passages.json" \
    --schema "$SCHEMA_PATH" \
    --report "orphan-closure-report.json"
echo ""

echo "--- Step 8: Verify Import Readiness ---"
$VENV "$SCRIPT_DIR/verify_engram.py" "$OUTDIR/engram.json" \
    --schema "$SCHEMA_PATH" \
    --output "$OUTDIR"
VERIFY_EXIT=$?
if [ $VERIFY_EXIT -eq 1 ]; then
    echo ""
    echo "CRITICAL: Import readiness gate failed."
    echo "Run with --fix to attempt auto-repair:"
    echo "  python3 scripts/verify_engram.py $OUTDIR/engram.json --fix --output $OUTDIR"
fi
echo ""

echo "--- Step 9: Dimensional Richness ---"
RICHNESS_BASELINE=""
if [ -f "$OUTDIR/richness-report.json" ]; then
    RICHNESS_BASELINE="$OUTDIR/richness-baseline.json"
    cp "$OUTDIR/richness-report.json" "$RICHNESS_BASELINE"
fi
$VENV "$SCRIPT_DIR/dimensional_richness.py" "$OUTDIR/engram.json" \
    -o "$OUTDIR/richness-report.json"
echo ""

if [ -n "$RICHNESS_BASELINE" ]; then
    echo "--- Step 9b: Quality Regression Check ---"
    $VENV "$SCRIPT_DIR/dimensional_richness.py" "$OUTDIR/engram.json" \
        --compare "$RICHNESS_BASELINE" \
        -o "$OUTDIR/regression-report.json" || true
    echo ""
fi

# Update corpus-wide richness matrix if biographies root is discoverable
BIOS_ROOT="$(dirname "$OUTDIR")"
if [ -d "$BIOS_ROOT" ] && ls "$BIOS_ROOT"/*/engram.json >/dev/null 2>&1; then
    echo "--- Updating corpus coverage matrix ---"
    $VENV "$SCRIPT_DIR/dimensional_richness.py" --corpus "$BIOS_ROOT" \
        -o "$BIOS_ROOT/richness-matrix.json"
    echo ""
fi

PIPELINE_DURATION_MS=$(( (SECONDS - PIPELINE_START_SECONDS) * 1000 ))

# --- Emit pipeline_complete event ---
$VENV -c "
import sys, json; sys.path.insert(0, '$SCRIPT_DIR')
from pipeline_events import PipelineEventEmitter
e = PipelineEventEmitter('$CORPUS')
m = json.load(open('$MANIFEST'))
total_passes = len(m['passes'])
e.pipeline_complete(total_duration_ms=${PIPELINE_DURATION_MS}, summary={'total_passes': total_passes, 'converged': m['converged']})
e.close()
"

# Print convergence summary
echo "=== Pipeline Complete ==="
$VENV -c "
import json
m = json.load(open('$MANIFEST'))
for p in m['passes']:
    print(f\"  Pass {p['pass']}: {p['new_memories']} new memories, {p.get('new_entities', 0)} new entities, {p.get('new_edges', 0)} new edges\")
print(f\"  Total passes: {len(m['passes'])}\")
print(f\"  Converged: {m['converged']}\")
"
echo ""
echo "Outputs:"
echo "  $CORPUS/passages.json        — chunked passages"
echo "  $CORPUS/nlp-baseline.json    — NLP entity concordance"
echo "  $CORPUS/gap-sweep.json       — LLM gap findings"
echo "  $CORPUS/structure.json       — extracted graph structure"
echo "  $CORPUS/enriched.json        — cognitively enriched data"
echo "  $OUTDIR/engram.json          — consolidated engram"
echo "  $CORPUS/manifest.json        — convergence state"
echo "  $CORPUS/trajectories.json    — cross-memory trajectories"
echo "  $CORPUS/coverage-report.json — coverage audit"
echo "  $OUTDIR/dangling-resolution-report.json — dangling edge resolution"
echo "  $OUTDIR/orphan-closure-report.json — co-location gap closure"
echo "  $OUTDIR/verification-report.json — import readiness"
echo "  $OUTDIR/richness-report.json    — dimensional richness scores"
