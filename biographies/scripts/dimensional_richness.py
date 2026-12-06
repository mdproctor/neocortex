"""Dimensional richness scorer for cognitive engrams.

Scores each of the 15 §0.2 cognitive richness dimensions as RICH/ADEQUATE/THIN
based on heuristics applied to engram.json data. Produces a richness report (JSON)
and an optional corpus-wide coverage matrix.

Usage:
    python3 dimensional_richness.py <engram.json> [-o report.json]
    python3 dimensional_richness.py --corpus <biographies-dir> [-o matrix.json]
"""

import argparse
import json
import os
import sys
from dataclasses import dataclass, field, asdict
from typing import Any


DIMENSIONS = [
    "affect",
    "occ_emotions",
    "sec_appraisal",
    "action_tendencies",
    "drive_impact",
    "caps_inputs",
    "goal_system",
    "relationships",
    "cognitive_distortions",
    "moral_reasoning",
    "defense_mechanisms",
    "theory_of_mind",
    "cultural_context",
    "sub_thoughts",
    "habituation",
]

RICH_THRESHOLD = "RICH"
ADEQUATE_THRESHOLD = "ADEQUATE"
THIN_THRESHOLD = "THIN"


@dataclass
class DimensionScore:
    dimension: str
    grade: str
    evidence_count: int
    total_applicable: int
    coverage_pct: float
    detail: str


@dataclass
class RichnessReport:
    subject: str
    total_memories: int
    total_nodes: int
    total_edges: int
    dimensions: list[DimensionScore] = field(default_factory=list)
    summary: dict = field(default_factory=dict)


def _grade(pct: float, rich_thresh: float = 0.60, adequate_thresh: float = 0.30) -> str:
    if pct >= rich_thresh:
        return RICH_THRESHOLD
    if pct >= adequate_thresh:
        return ADEQUATE_THRESHOLD
    return THIN_THRESHOLD


def _experience_memories(memories: list[dict]) -> list[dict]:
    return [m for m in memories if m.get("domain") == "experience"]


def score_affect(engram: dict) -> DimensionScore:
    """PAD scores on memories — RICH if ≥60% have non-trivial PAD values."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("affect", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    for m in mems:
        pad = m.get("pad")
        if not pad or not isinstance(pad, dict):
            continue
        vals = [abs(pad.get(k, 0)) for k in ("pleasure", "arousal", "dominance")]
        if any(v > 0.1 for v in vals):
            count += 1

    pct = count / total
    return DimensionScore("affect", _grade(pct), count, total, pct,
                          f"{count}/{total} experience memories have non-trivial PAD")


def score_occ_emotions(engram: dict) -> DimensionScore:
    """OCC emotions — RICH if ≥10 distinct types appear across memories."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("occ_emotions", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    types_seen = set()
    mems_with_occ = 0
    for m in mems:
        occ = m.get("occ_emotions", [])
        if occ:
            mems_with_occ += 1
            for e in occ:
                t = e.get("type", "")
                if t:
                    types_seen.add(t)

    type_count = len(types_seen)
    coverage = mems_with_occ / total if total else 0

    if type_count >= 10 and coverage >= 0.50:
        grade = RICH_THRESHOLD
    elif type_count >= 5 and coverage >= 0.25:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("occ_emotions", grade, type_count, total, coverage,
                          f"{type_count} distinct OCC types across {mems_with_occ}/{total} memories")


def score_sec_appraisal(engram: dict) -> DimensionScore:
    """SEC appraisal dimensions — RICH if ≥60% of experience memories have populated SEC."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("sec_appraisal", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    for m in mems:
        sec = m.get("sec") or m.get("sec_appraisal")
        if sec and isinstance(sec, dict):
            vals = [v for v in sec.values() if isinstance(v, (int, float))]
            if len(vals) >= 3:
                count += 1

    pct = count / total
    return DimensionScore("sec_appraisal", _grade(pct), count, total, pct,
                          f"{count}/{total} experience memories have SEC appraisal")


def score_action_tendencies(engram: dict) -> DimensionScore:
    """Action tendencies — RICH if ≥60% have non-trivial tendencies."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("action_tendencies", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    types_seen = set()
    for m in mems:
        at = m.get("action_tendencies", [])
        if at:
            has_nontrivial = False
            for t in at:
                intensity = t.get("intensity", 0)
                if isinstance(intensity, (int, float)) and intensity > 0.2:
                    has_nontrivial = True
                    types_seen.add(t.get("type", ""))
            if has_nontrivial:
                count += 1

    pct = count / total
    type_count = len(types_seen)
    if pct >= 0.60 and type_count >= 4:
        grade = RICH_THRESHOLD
    elif pct >= 0.30 and type_count >= 2:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("action_tendencies", grade, count, total, pct,
                          f"{count}/{total} memories with non-trivial tendencies, {type_count} distinct types")


def score_drive_impact(engram: dict) -> DimensionScore:
    """Drive impact — RICH if ≥60% have drive impact with ≥3 axes populated."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("drive_impact", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    for m in mems:
        di = m.get("drive_impact")
        if di and isinstance(di, dict):
            axes = [k for k in ("curiosity", "competence", "affiliation", "autonomy")
                    if k in di and isinstance(di[k], (int, float)) and abs(di[k]) > 0.1]
            if len(axes) >= 3:
                count += 1

    pct = count / total
    return DimensionScore("drive_impact", _grade(pct), count, total, pct,
                          f"{count}/{total} experience memories have ≥3-axis drive impact")


def score_caps_inputs(engram: dict) -> DimensionScore:
    """CAPS inputs — RICH if ≥50% have CAPS inputs with ≥3 non-trivial fields."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("caps_inputs", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    all_fields = set()
    for m in mems:
        ci = m.get("caps_inputs")
        if ci and isinstance(ci, dict):
            active = [k for k, v in ci.items()
                      if isinstance(v, (int, float)) and v > 0.3]
            if len(active) >= 3:
                count += 1
                all_fields.update(active)

    pct = count / total
    if pct >= 0.50 and len(all_fields) >= 5:
        grade = RICH_THRESHOLD
    elif pct >= 0.25 and len(all_fields) >= 3:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("caps_inputs", grade, count, total, pct,
                          f"{count}/{total} memories with ≥3 active CAPS inputs, {len(all_fields)} distinct fields")


def score_goal_system(engram: dict) -> DimensionScore:
    """Goal system — RICH if ≥15 goal nodes AND ≥50% of experience memories have goal_impacts."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    goal_nodes = [n for n in engram.get("nodes", []) if n.get("subgraph_type") == "goal"]
    goal_count = len(goal_nodes)

    mems_with_goals = sum(1 for m in mems if m.get("goal_impacts"))
    goal_coverage = mems_with_goals / total if total else 0

    statuses = set()
    for n in goal_nodes:
        s = n.get("status")
        if s:
            statuses.add(s)

    if goal_count >= 15 and goal_coverage >= 0.50 and len(statuses) >= 2:
        grade = RICH_THRESHOLD
    elif goal_count >= 5 and goal_coverage >= 0.25:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("goal_system", grade, goal_count, total, goal_coverage,
                          f"{goal_count} goal nodes, {mems_with_goals}/{total} memories with goal impacts, "
                          f"{len(statuses)} distinct statuses")


def score_relationships(engram: dict) -> DimensionScore:
    """Relationships — RICH if ≥5 person nodes, relationship memories, and BDI data."""
    person_nodes = [n for n in engram.get("nodes", []) if n.get("subgraph_type") == "person"]
    person_count = len(person_nodes)

    rel_mems = [m for m in engram["memories"] if m.get("domain") == "relationship"]
    rel_count = len(rel_mems)

    ee = engram.get("entity_enrichments", {})
    bdi_count = sum(1 for e in ee.values()
                    if e.get("relationship_bdi") and len(e["relationship_bdi"]) > 0)

    rel_edges = sum(1 for e in engram.get("edges", [])
                    if e.get("type") in ("married-to", "affair-with", "parent-of", "child-of",
                                         "friend-of", "mentored-by", "collaborated-with",
                                         "treated-by", "rival-of", "betrayed-by"))

    if person_count >= 5 and rel_count >= 10 and bdi_count >= 3:
        grade = RICH_THRESHOLD
    elif person_count >= 3 and (rel_count >= 5 or bdi_count >= 1):
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("relationships", grade, person_count, rel_count, 0.0,
                          f"{person_count} person nodes, {rel_count} relationship memories, "
                          f"{bdi_count} entities with BDI, {rel_edges} relationship edges")


def score_cognitive_distortions(engram: dict) -> DimensionScore:
    """Cognitive distortions — RICH if ≥5 distinct types across ≥30% of experience memories."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("cognitive_distortions", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    types_seen = set()
    mems_with = 0
    for m in mems:
        cd = m.get("cognitive_distortions", [])
        real = [d for d in cd if d.get("type") not in ("none_present", None, "")]
        if real:
            mems_with += 1
            for d in real:
                types_seen.add(d.get("type", ""))

    type_count = len(types_seen)
    coverage = mems_with / total

    if type_count >= 5 and coverage >= 0.30:
        grade = RICH_THRESHOLD
    elif type_count >= 3 and coverage >= 0.15:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("cognitive_distortions", grade, type_count, total, coverage,
                          f"{type_count} distinct distortion types across {mems_with}/{total} memories")


_MORAL_KEYWORDS = [
    "moral", "ethical", "justice", "fairness", "loyalty", "duty", "honor",
    "right and wrong", "conscience", "guilt", "shame", "righteous",
    "obligation", "principle", "virtue", "sin", "transgression",
    "sanctity", "sacred", "dignity", "compassion", "cruelty",
]

_DEFENSE_KEYWORDS = [
    "sublimation", "denial", "projection", "rationalization", "repression",
    "displacement", "intellectualization", "reaction formation",
    "compartmentalization", "regression", "humor as defense",
    "channeled", "redirected anger", "refused to acknowledge",
    "transformed pain into", "suppressed", "avoided confronting",
    "pretended", "masked", "converted suffering",
]

_TOM_KEYWORDS = [
    "believed that he", "believed that she", "believed they",
    "thought he was", "thought she was", "thought they were",
    "assumed his", "assumed her", "assumed their",
    "suspected that", "read as", "misread", "perceived his",
    "perceived her", "perceived their", "interpreted his",
    "interpreted her", "attributed to", "saw him as", "saw her as",
    "understood that", "misjudged", "intuited",
]

_CULTURAL_KEYWORDS = [
    "society", "cultural", "tradition", "convention", "norm",
    "expectation", "role", "class", "status", "gender role",
    "colonial", "revolution", "political", "movement", "era",
    "generation", "institution", "custom", "taboo", "forbidden",
    "acceptable", "community", "social pressure",
]


def _keyword_count(texts: list[str], keywords: list[str]) -> int:
    count = 0
    for text in texts:
        lower = text.lower()
        for kw in keywords:
            if kw in lower:
                count += 1
                break
    return count


def score_moral_reasoning(engram: dict) -> DimensionScore:
    """Moral reasoning — structured field (moral_reasoning) + keyword fallback."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("moral_reasoning", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    structured_count = sum(1 for m in mems if m.get("moral_reasoning"))
    foundations = set()
    for m in mems:
        for mr in m.get("moral_reasoning", []):
            f = mr.get("foundation", "")
            if f:
                foundations.add(f)

    texts = [m.get("text", "") for m in mems]
    keyword_count = _keyword_count(texts, _MORAL_KEYWORDS)

    count = max(structured_count, keyword_count)
    pct = count / total

    if (structured_count >= 8 and len(foundations) >= 3) or (count >= 10 and pct >= 0.15):
        grade = RICH_THRESHOLD
    elif (structured_count >= 3 and len(foundations) >= 2) or (count >= 4 and pct >= 0.05):
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("moral_reasoning", grade, count, total, pct,
                          f"{structured_count} structured + {keyword_count} keyword hits, "
                          f"{len(foundations)} moral foundations")


def score_defense_mechanisms(engram: dict) -> DimensionScore:
    """Defense mechanisms — structured field (defense_mechanisms) + keyword fallback."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("defense_mechanisms", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    structured_count = sum(1 for m in mems if m.get("defense_mechanisms"))
    types_seen = set()
    for m in mems:
        for dm in m.get("defense_mechanisms", []):
            t = dm.get("type", "")
            if t:
                types_seen.add(t)

    texts = []
    for m in mems:
        texts.append(m.get("text", ""))
        for st in m.get("sub_thoughts", []):
            texts.append(st.get("text", ""))
    keyword_count = _keyword_count(texts, _DEFENSE_KEYWORDS)

    count = max(structured_count, keyword_count)

    if (structured_count >= 5 and len(types_seen) >= 3) or count >= 8:
        grade = RICH_THRESHOLD
    elif (structured_count >= 2 and len(types_seen) >= 2) or count >= 3:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("defense_mechanisms", grade, count, total,
                          count / total if total else 0,
                          f"{structured_count} structured ({len(types_seen)} types) + "
                          f"{keyword_count} keyword hits")


def score_theory_of_mind(engram: dict) -> DimensionScore:
    """Theory of mind — structured field + entity enrichments with BDI + keyword detection."""
    ee = engram.get("entity_enrichments", {})
    tom_entities = sum(1 for e in ee.values()
                       if e.get("theory_of_mind") and len(e["theory_of_mind"]) > 0)
    bdi_entries = sum(len(e.get("relationship_bdi", []))
                      for e in ee.values() if e.get("relationship_bdi"))

    mems = _experience_memories(engram["memories"])
    total = len(mems)

    structured_count = sum(1 for m in mems if m.get("theory_of_mind"))
    targets = set()
    for m in mems:
        for tom in m.get("theory_of_mind", []):
            t = tom.get("target", "")
            if t:
                targets.add(t)

    texts = [m.get("text", "") for m in mems]
    keyword_hits = _keyword_count(texts, _TOM_KEYWORDS)

    if (structured_count >= 8 and len(targets) >= 3) or (tom_entities >= 5 and bdi_entries >= 5):
        grade = RICH_THRESHOLD
    elif (structured_count >= 3 or tom_entities >= 2 or bdi_entries >= 3 or keyword_hits >= 5):
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("theory_of_mind", grade, max(structured_count, tom_entities),
                          total, 0.0,
                          f"{structured_count} structured ({len(targets)} targets), "
                          f"{tom_entities} entity enrichments, {bdi_entries} BDI entries, "
                          f"{keyword_hits} keyword hits")


def score_cultural_context(engram: dict) -> DimensionScore:
    """Cultural context — structured field + keyword detection + concept/org nodes."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)

    structured_count = sum(1 for m in mems if m.get("cultural_context"))
    stances = set()
    for m in mems:
        for cc in m.get("cultural_context", []):
            s = cc.get("subject_stance", "")
            if s:
                stances.add(s)

    cultural_nodes = [n for n in engram.get("nodes", [])
                      if n.get("subgraph_type") in ("concept", "organisation")]
    node_count = len(cultural_nodes)

    texts = [m.get("text", "") for m in mems]
    keyword_hits = _keyword_count(texts, _CULTURAL_KEYWORDS)

    count = max(structured_count, keyword_hits)

    if (structured_count >= 10 and len(stances) >= 3) or (keyword_hits >= 15 and node_count >= 5):
        grade = RICH_THRESHOLD
    elif (structured_count >= 4 and len(stances) >= 2) or (keyword_hits >= 5 and node_count >= 2):
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("cultural_context", grade, count, total,
                          count / total if total else 0,
                          f"{structured_count} structured ({len(stances)} stances), "
                          f"{keyword_hits} keyword hits, {node_count} concept/org nodes")


def score_sub_thoughts(engram: dict) -> DimensionScore:
    """Sub-thoughts — RICH if ≥60% of experience memories have ≥3 sub-thought types."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("sub_thoughts", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    count = 0
    all_types = set()
    for m in mems:
        sts = m.get("sub_thoughts", [])
        types_in_mem = set(st.get("type", "") for st in sts)
        types_in_mem.discard("")
        if len(types_in_mem) >= 3:
            count += 1
        all_types.update(types_in_mem)

    pct = count / total
    type_count = len(all_types)

    if pct >= 0.60 and type_count >= 5:
        grade = RICH_THRESHOLD
    elif pct >= 0.30 and type_count >= 3:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("sub_thoughts", grade, count, total, pct,
                          f"{count}/{total} memories with ≥3 sub-thought types, {type_count} distinct types")


def score_habituation(engram: dict) -> DimensionScore:
    """Habituation — RICH if ≥3 memories show response change over time for the same stimulus."""
    mems = _experience_memories(engram["memories"])
    total = len(mems)
    if total == 0:
        return DimensionScore("habituation", THIN_THRESHOLD, 0, 0, 0.0, "No experience memories")

    mems_with_hab = 0
    habituated_count = 0
    familiar_count = 0
    novel_count = 0
    for m in mems:
        h = m.get("habituation")
        if h and isinstance(h, dict):
            mems_with_hab += 1
            novelty = h.get("novelty", "")
            if novelty == "habituated":
                habituated_count += 1
            elif novelty == "familiar":
                familiar_count += 1
            elif novelty == "novel":
                novel_count += 1

    coverage = mems_with_hab / total if total else 0

    has_trajectory = habituated_count >= 3
    has_variety = (habituated_count > 0 and familiar_count > 0 and novel_count > 0)

    if has_trajectory and has_variety and coverage >= 0.50:
        grade = RICH_THRESHOLD
    elif (habituated_count >= 1 or familiar_count >= 3) and coverage >= 0.30:
        grade = ADEQUATE_THRESHOLD
    else:
        grade = THIN_THRESHOLD

    return DimensionScore("habituation", grade, habituated_count, total, coverage,
                          f"{mems_with_hab}/{total} with habituation data: "
                          f"{novel_count} novel, {familiar_count} familiar, {habituated_count} habituated")


SCORERS = [
    score_affect,
    score_occ_emotions,
    score_sec_appraisal,
    score_action_tendencies,
    score_drive_impact,
    score_caps_inputs,
    score_goal_system,
    score_relationships,
    score_cognitive_distortions,
    score_moral_reasoning,
    score_defense_mechanisms,
    score_theory_of_mind,
    score_cultural_context,
    score_sub_thoughts,
    score_habituation,
]


def score_engram(engram: dict) -> RichnessReport:
    subject = engram.get("subject", "unknown")
    total_memories = len(engram.get("memories", []))
    total_nodes = len(engram.get("nodes", []))
    total_edges = len(engram.get("edges", []))

    report = RichnessReport(
        subject=subject,
        total_memories=total_memories,
        total_nodes=total_nodes,
        total_edges=total_edges,
    )

    for scorer in SCORERS:
        report.dimensions.append(scorer(engram))

    grades = [d.grade for d in report.dimensions]
    report.summary = {
        "rich": grades.count(RICH_THRESHOLD),
        "adequate": grades.count(ADEQUATE_THRESHOLD),
        "thin": grades.count(THIN_THRESHOLD),
        "total": len(grades),
    }

    return report


def corpus_matrix(biographies_dir: str) -> dict:
    """Score all engrams in the biographies directory and produce a coverage matrix."""
    matrix = {}
    subjects = []

    for entry in sorted(os.listdir(biographies_dir)):
        engram_path = os.path.join(biographies_dir, entry, "engram.json")
        if not os.path.isfile(engram_path):
            continue

        with open(engram_path) as f:
            engram = json.load(f)

        report = score_engram(engram)
        name = entry.replace("-", " ").title()
        subjects.append(name)
        matrix[name] = {d.dimension: d.grade for d in report.dimensions}

    thin_columns = []
    for dim in DIMENSIONS:
        grades = [matrix[s].get(dim, THIN_THRESHOLD) for s in subjects]
        if all(g == THIN_THRESHOLD for g in grades):
            thin_columns.append(dim)

    return {
        "subjects": subjects,
        "dimensions": DIMENSIONS,
        "matrix": matrix,
        "thin_columns": thin_columns,
        "per_subject_summary": {
            s: {
                "rich": sum(1 for d in DIMENSIONS if matrix[s].get(d) == RICH_THRESHOLD),
                "adequate": sum(1 for d in DIMENSIONS if matrix[s].get(d) == ADEQUATE_THRESHOLD),
                "thin": sum(1 for d in DIMENSIONS if matrix[s].get(d) == THIN_THRESHOLD),
            }
            for s in subjects
        },
    }


def print_matrix(result: dict) -> None:
    subjects = result["subjects"]
    dims = result["dimensions"]
    matrix = result["matrix"]

    short_names = {
        "affect": "Affect",
        "occ_emotions": "OCC",
        "sec_appraisal": "SEC",
        "action_tendencies": "Action",
        "drive_impact": "Drive",
        "caps_inputs": "CAPS",
        "goal_system": "Goals",
        "relationships": "Rel",
        "cognitive_distortions": "Distort",
        "moral_reasoning": "Moral",
        "defense_mechanisms": "Defense",
        "theory_of_mind": "ToM",
        "cultural_context": "Cultural",
        "sub_thoughts": "Sub-thought",
        "habituation": "Habit",
    }

    grade_abbrev = {RICH_THRESHOLD: "RICH", ADEQUATE_THRESHOLD: "ADQ", THIN_THRESHOLD: "THIN"}

    col_width = 6
    subj_width = max(len(s) for s in subjects) + 2

    header_parts = [f"{'':>{subj_width}s}"]
    for d in dims:
        name = short_names.get(d, d[:8])
        header_parts.append(f" {name:>{col_width}s}")
    print("".join(header_parts))

    for subj in subjects:
        row = [f"{subj:<{subj_width}s}"]
        for d in dims:
            g = matrix[subj].get(d, THIN_THRESHOLD)
            row.append(f" {grade_abbrev[g]:>{col_width}s}")
        print("".join(row))

    if result.get("thin_columns"):
        print()
        thin_names = [short_names.get(c, c) for c in result["thin_columns"]]
        print(f"Corpus-wide THIN columns: {', '.join(thin_names)}")


def main():
    parser = argparse.ArgumentParser(description="Dimensional richness scorer for cognitive engrams")
    parser.add_argument("engram", nargs="?", help="Path to engram.json")
    parser.add_argument("-o", "--output", help="Output report path (JSON)")
    parser.add_argument("--corpus", help="Biographies directory for corpus-wide matrix")
    args = parser.parse_args()

    if args.corpus:
        result = corpus_matrix(args.corpus)
        print_matrix(result)
        if args.output:
            with open(args.output, "w") as f:
                json.dump(result, f, indent=2)
            print(f"\nMatrix written to {args.output}")
        return

    if not args.engram:
        parser.error("Either engram.json path or --corpus is required")

    with open(args.engram) as f:
        engram = json.load(f)

    report = score_engram(engram)

    print(f"=== Dimensional Richness Report: {report.subject} ===")
    print(f"Memories: {report.total_memories}  Nodes: {report.total_nodes}  Edges: {report.total_edges}")
    print()

    for d in report.dimensions:
        marker = {"RICH": "●", "ADEQUATE": "◐", "THIN": "○"}[d.grade]
        print(f"  {marker} {d.dimension:25s} {d.grade:8s}  {d.detail}")
    print()
    print(f"Summary: {report.summary['rich']} RICH, {report.summary['adequate']} ADEQUATE, "
          f"{report.summary['thin']} THIN (of {report.summary['total']})")

    if args.output:
        with open(args.output, "w") as f:
            json.dump(asdict(report), f, indent=2)
        print(f"\nReport written to {args.output}")


if __name__ == "__main__":
    main()
