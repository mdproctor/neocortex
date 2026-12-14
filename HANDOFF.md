# HANDOFF — casehub-neocortex

## Last Session

Completed #1375 — Generation quality improvement (Phase E of pipeline cycle epic #1370).

Split the monolithic LLM extraction prompt into three focused sequential passes:
- **Pass 1 (Structure):** entities + relationships only, with connectivity enforcement
- **Pass 2 (Enrichment):** properties, PAD affect, cognitive entities with graph context
- **Pass 3 (Synthesis):** cross-passage relationship discovery after all passages processed

Added quality measurement infrastructure:
- `GenerationBaseline` / `QualitySnapshot` records with pre/post-gestation distinction and pipeline provenance
- `BaselineIO` for Jackson-based JSON serialization
- `VarianceEnvelope` / `MetricRange` with Bessel-corrected sample stdDev and combined standard error significance test
- `QualityComparison` for cross-subject analysis (framework ready, exercised when Franklin lands)
- Prompt version tracking via `MindMapExtractor.PROMPT_VERSION` ("v2-multipass")

Updated `DarwinGenerationTest` to use all 26 biography passages (was 10) with quality baseline output. Registered cognitive edge types (`holds-belief`, `holds-intention`, etc.) in `GenerationPipeline.createSubgraphs()`.

Code review applied 6 fixes: Bessel's correction in variance, holder assertion in EnrichmentJsonParserTest, nodesBySubgraph computation in test snapshot, entity query limit increase (1000→10000), subgraph lookup hoist, .gitignore additions.

## Immediate Next Step

#1365 — Commission Franklin through Java pipeline (L/Med). This is the next queue item. The generation pipeline now has multi-pass extraction, quality baselines, and variance measurement — Franklin would be the first subject to exercise the cross-subject comparison framework.

## Queue State

Active: #1365. Waiting: #1380, #1381, #1382, #1383. Deferred: GenerationVarianceTest multi-run class (S/Low).

## Review Notes (not filed as issues)

- `parseEnrichment` user prompt includes entity properties but not neighbour edges (spec says both — improvement opportunity)
- `parseSynthesis` lists entity names but not passage excerpts (token budget tradeoff)
- `QualityComparison` outlier threshold changed from >0.2 to >=0.15 (framework not exercised yet)
- PROMPT_VERSION started at v2 (spec said start v1, switch to v2 — control run hasn't happened)

## References

- `docs/specs/issue-1375-generation-quality/2026-12-14-generation-quality-improvement-design.md` — design spec
- `docs/plans/2026-12-14-generation-quality-improvement.md` — implementation plan
- `docs/blog/2026-12-14-mdp08-why-the-graph-was-half-orphans.md` — diary entry
- `mindmap-intelligence/.../MindMapExtractor.java` — 3 new prompts + parse methods
- `mindmap-intelligence/.../EnrichmentJsonParser.java` — enrichment response parser
- `generation-pipeline/.../GenerationPipeline.java` — multi-pass wiring
- `generation-pipeline/.../GenerationBaseline.java` — quality baseline record
- `generation-pipeline/.../VarianceEnvelope.java` — variance measurement
- `generation-pipeline/.../QualityComparison.java` — cross-subject comparison
