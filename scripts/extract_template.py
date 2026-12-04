"""Phase 3: Extract reusable personality template from enriched corpus.

Aggregates enriched corpus data, derives generalised schemas via LLM,
derives disposition axes, and exports a BiographyProfile-format YAML.

Usage:
    python3 extract_template.py --corpus corpus.json --output template.yaml --template-name frida
"""
import json
import re
import sys
from pathlib import Path


def aggregate_patterns(corpus):
    """Aggregate enrichment patterns across all memories in the corpus."""
    emotions = {}
    sec_sums = {}
    sec_counts = {}
    distortions = {}
    drive_sums = {}
    drive_counts = {}
    action_tendencies = {}
    caps_patterns = []

    for memory in corpus.get("memories", []):
        enrichment = memory.get("enrichment", {})
        if not enrichment:
            continue

        for emotion in enrichment.get("occ_emotions", []):
            etype = emotion["type"]
            if etype not in emotions:
                emotions[etype] = {"total_intensity": 0.0, "count": 0}
            emotions[etype]["total_intensity"] += emotion.get("intensity", 0.0)
            emotions[etype]["count"] += 1

        for dim, val in enrichment.get("sec_dimensions", {}).items():
            sec_sums[dim] = sec_sums.get(dim, 0.0) + val
            sec_counts[dim] = sec_counts.get(dim, 0) + 1

        for dist in enrichment.get("cognitive_distortions", []):
            dtype = dist["type"]
            if dtype not in distortions:
                distortions[dtype] = {"frequency": 0, "contexts": []}
            distortions[dtype]["frequency"] += 1
            ctx = dist.get("context")
            if ctx:
                distortions[dtype]["contexts"].append(ctx)

        for axis, impact in enrichment.get("drive_impacts", {}).items():
            drive_sums[axis] = drive_sums.get(axis, 0.0) + impact
            drive_counts[axis] = drive_counts.get(axis, 0) + 1

        for tendency in enrichment.get("action_tendencies", []):
            ttype = tendency["type"]
            if ttype not in action_tendencies:
                action_tendencies[ttype] = {"total_readiness": 0.0, "count": 0}
            action_tendencies[ttype]["total_readiness"] += tendency.get("readiness", 0.0)
            action_tendencies[ttype]["count"] += 1

    for entry in corpus.get("entity_enrichment", {}).get("caps_patterns", []):
        caps_patterns.append(entry)

    return {
        "dominant_emotions": {
            k: {"frequency": v["count"],
                "avg_intensity": v["total_intensity"] / v["count"]}
            for k, v in emotions.items()
        },
        "sec_bias": {
            k: sec_sums[k] / sec_counts[k] for k in sec_sums
        },
        "dominant_distortions": distortions,
        "drive_profile": {
            k: drive_sums[k] / drive_counts[k] for k in drive_sums
        },
        "action_tendencies": {
            k: {"frequency": v["count"],
                "avg_readiness": v["total_readiness"] / v["count"]}
            for k, v in action_tendencies.items()
        },
        "caps_patterns": caps_patterns,
    }


_PROPER_NOUN_PATTERN = re.compile(
    r"\b[A-Z][a-z]+(?:\s+[A-Z][a-z]+)*\b"
)
_GENERIC_WORDS = frozenset({
    "The", "This", "That", "These", "Those", "Under", "When", "Where",
    "Physical", "Creative", "Emotional", "Mental", "Social", "Total",
    "Trust", "Pain", "Art", "Loss", "Fear", "Hope", "Love", "Anger",
    "I", "My", "One", "Self", "Others", "People",
})


def scrub_proper_nouns(schemas):
    """Remove likely proper nouns from schema texts (NER-lite)."""
    result = []
    for schema in schemas:
        text = schema["text"]
        scrubbed = _PROPER_NOUN_PATTERN.sub(
            lambda m: m.group(0) if m.group(0).split()[0] in _GENERIC_WORDS else "one",
            text,
        )
        entry = dict(schema)
        entry["text"] = scrubbed
        result.append(entry)
    return result


_SCHEMA_SYSTEM_PROMPT = """\
You are extracting generalised personality schemas from aggregated behavioural \
patterns. Each schema captures an instinct — a recurring cognitive, emotional, \
or behavioural pattern — without autobiographical detail.

Output JSON with a "schemas" array. Each schema has:
- id: short identifier (s1, s2, ...)
- schema_type: one of formative, distortion-tendency, appraisal-bias, \
drive-narrative, behavioural-pattern
- text: one sentence, general (no names, no specific events)
- confidence: 0.0-1.0
- related_schemas: list of ids this schema relates to (optional)
- properties: dict of additional typed properties (optional)

Generate 15-25 schemas covering:
- Dominant emotional patterns and their triggers
- Cognitive distortion tendencies and contexts
- SEC appraisal biases
- Drive-axis narratives
- Behavioural response patterns (approach/avoidance/creative coping)
"""


def derive_schemas(aggregated, llm_fn=None):
    """Derive generalised schemas from aggregated patterns via LLM.

    Args:
        aggregated: Output of aggregate_patterns().
        llm_fn: Callable(prompt) -> str. The LLM generation function.
                Returns JSON string with {"schemas": [...]}.

    Returns:
        List of schema dicts.
    """
    if llm_fn is None:
        raise ValueError("llm_fn is required for schema derivation")

    prompt = (
        f"{_SCHEMA_SYSTEM_PROMPT}\n\n"
        f"Aggregated patterns:\n{json.dumps(aggregated, indent=2)}\n\n"
        "Generate generalised schemas as JSON."
    )

    response = llm_fn(prompt)
    parsed = json.loads(response)
    schemas = parsed.get("schemas", [])

    schemas = scrub_proper_nouns(schemas)
    return schemas


_DISPOSITION_SYSTEM_PROMPT = """\
You are deriving a personality disposition profile from cognitive schemas. \
Map the schemas to the five disposition axes using canonical vocabulary terms, \
and estimate PID-5 facet scores.

The five axes and their canonical terms:
- ruleFollowing: principled / cautious / measured / flexible / spontaneous
- riskAppetite: bold / adventurous / measured / cautious / conservative
- socialOrient: gregarious / warm / measured / reserved / solitary
- conflictMode: competing / assertive / compromising / accommodating / avoiding
- autonomy: independent / self-directed / semi-autonomous / collaborative / dependent

PID-5 facets (0.0-1.0): anxiousness, emotional_lability, hostility, \
depressivity, impulsivity, risk_taking, suspiciousness, withdrawal, \
anhedonia, intimacy_avoidance, rigid_perfectionism, callousness, \
eccentricity

Output JSON:
{
  "axes": {"ruleFollowing": "term", ...},
  "pid5_facets": {"anxiousness": 0.6, ...}
}
"""


def derive_disposition(schemas, llm_fn=None):
    """Derive disposition profile from schemas via LLM.

    Args:
        schemas: List of schema dicts from derive_schemas().
        llm_fn: Callable(prompt) -> str.

    Returns:
        Dict with "axes" and "pid5_facets".
    """
    if llm_fn is None:
        raise ValueError("llm_fn is required for disposition derivation")

    schema_text = "\n".join(
        f"- [{s.get('schema_type', '?')}] {s['text']} (conf: {s.get('confidence', '?')})"
        for s in schemas
    )
    prompt = (
        f"{_DISPOSITION_SYSTEM_PROMPT}\n\n"
        f"Schemas:\n{schema_text}\n\n"
        "Derive the disposition profile as JSON."
    )

    response = llm_fn(prompt)
    return json.loads(response)


def export_template(template_name, schemas, disposition, output_path):
    """Export a BiographyProfile-format YAML template.

    Args:
        template_name: Name for the template.
        schemas: List of schema dicts.
        disposition: Dict with axes and pid5_facets.
        output_path: Path to write YAML file.
    """
    try:
        import yaml
    except ImportError:
        print("PyYAML required for YAML export. Install: pip install pyyaml",
              file=sys.stderr)
        raise

    cognitive_schemas = []
    for s in schemas:
        entry = {
            "id": s.get("id", ""),
            "schemaType": s.get("schema_type", "formative"),
            "text": s["text"],
            "confidence": s.get("confidence", 0.7),
            "origin": "INFERRED",
            "relatedSchemas": s.get("related_schemas", []),
            "properties": s.get("properties", {}),
        }
        cognitive_schemas.append(entry)

    entity_enrichment = {}
    if disposition.get("axes"):
        entity_enrichment["dispositionProfile"] = disposition["axes"]
    if disposition.get("pid5_facets"):
        entity_enrichment["pid5Facets"] = disposition["pid5_facets"]

    template = {
        "name": template_name,
        "cognitive-schema": cognitive_schemas,
        "entity-enrichment": entity_enrichment,
    }

    with open(output_path, "w") as f:
        yaml.dump(template, f, default_flow_style=False, sort_keys=False,
                  allow_unicode=True)


def main():
    import argparse
    parser = argparse.ArgumentParser(
        description="Phase 3: Extract personality template from enriched corpus"
    )
    parser.add_argument("--corpus", required=True, help="Path to corpus.json")
    parser.add_argument("--output", required=True, help="Output template YAML path")
    parser.add_argument("--template-name", required=True, help="Template name")
    parser.add_argument("--skip-llm", action="store_true",
                        help="Skip LLM derivation, output aggregated patterns only")
    args = parser.parse_args()

    corpus_path = Path(args.corpus)
    if not corpus_path.exists():
        print(f"Corpus file not found: {corpus_path}", file=sys.stderr)
        sys.exit(1)

    with open(corpus_path) as f:
        corpus = json.load(f)

    aggregated = aggregate_patterns(corpus)
    print(f"Aggregated: {len(aggregated['dominant_emotions'])} emotions, "
          f"{len(aggregated['sec_bias'])} SEC dimensions, "
          f"{len(aggregated['dominant_distortions'])} distortions, "
          f"{len(aggregated['drive_profile'])} drive axes")

    if args.skip_llm:
        output_path = Path(args.output)
        with open(output_path, "w") as f:
            json.dump({"aggregated": aggregated}, f, indent=2)
        print(f"Aggregated patterns written to {output_path}")
        return

    print("LLM derivation requires an llm_fn implementation.", file=sys.stderr)
    print("Use --skip-llm to output aggregated patterns, or integrate "
          "with the cognitive-workbench pipeline.", file=sys.stderr)
    sys.exit(1)


if __name__ == "__main__":
    main()
