## D1: Extraction architecture — sequential 2-pass + synthesis

**Choice:** Sequential focused passes (Approach A) — split the monolithic extraction prompt into Pass 1 (entity + relationship), Pass 2 (enrichment), and a final cross-passage synthesis pass.
**Alternatives:**
- Parallel angle-based extraction (B) — richer output but 4x cost and complex entity deduplication across angles
- Extract → critique → re-extract (C) — simpler but limited ceiling; patches symptoms rather than fixing root cause
**Rationale:** The monolithic prompt's attention diffusion is the root cause of 51% orphan ratio. Separating structure from depth lets each prompt be sharper. Cross-passage synthesis catches relationships invisible to per-passage processing.
**Trade-offs:** 2x LLM call cost (26→53 per subject). Sequential dependency within each passage (Pass 2 waits on Pass 1).
**Sources:** `MindMapExtractor.java:53-96` (current SYSTEM_PROMPT), `biographies/darwin/quality-baseline.json` (orphan/coverage metrics)
**Exploration:** quick
**Status:** captured

## D2: Variance envelope before quality claims

**Choice:** Establish run-to-run variance by running the pipeline N times on the same input, measuring the spread, and only claiming improvement when delta exceeds the noise floor.
**Alternatives:**
- Trust single-run comparisons — cheaper but unreliable given observed 68-edge variation between runs
**Rationale:** DarwinGestationTest showed 1369 vs 1370 nodes, 18235 vs 18303 edges between runs. Without knowing the noise floor, prompt improvements can't be distinguished from random variation.
**Trade-offs:** Requires multiple LLM-eval runs to establish the envelope, which costs time and API spend.
**Sources:** User observation of quality-baseline.json drift between runs
**Exploration:** quick
**Status:** captured

## D3: Pinned baseline with separate latest snapshot

**Choice:** Pin `quality-baseline.json` as a committed reference. Each test run writes a separate `quality-latest.json`. Tests assert that latest is within bounds of (or better than) the pinned baseline.
**Alternatives:**
- Keep current overwrite-on-each-run approach — no stable reference to compare against
**Rationale:** Current approach overwrites the baseline on every run, destroying the reference point. Pinning separates the floor from the observation.
**Trade-offs:** Manual re-pinning needed when a genuine improvement is confirmed and accepted as the new floor.
**Sources:** `biographies/darwin/quality-baseline.json` (current overwrite behaviour), `DarwinGestationTest.java`
**Exploration:** quick
**Status:** captured

## D4: Scope — variance + multi-pass + versioning; cross-subject as infrastructure

**Choice:** Scope #1375 to three workstreams: variance envelope, multi-pass extraction, and prompt versioning. Cross-subject comparison included as infrastructure (the framework) but not exercised with real data until Franklin (#1365) is commissioned.
**Alternatives:**
- Include full cross-subject comparison — blocked by #1365 (Franklin not yet through the pipeline)
- Exclude cross-subject entirely — misses the acceptance criterion
**Rationale:** Franklin commissioning is a separate issue. Building the comparison framework now means it's ready when Franklin lands.
**Trade-offs:** Cross-subject comparison acceptance criterion is partially fulfilled (framework exists, no second dataset to compare).
**Sources:** `.plan` queue (#1365 waiting), issue #1375 acceptance criteria
**Exploration:** quick
**Status:** captured

## D5: Input data — existing passages.json, not engram regeneration

**Choice:** Use Darwin's existing 26-passage `passages.json` as input. No biography rewriting, no engram regeneration, no corpus re-preparation.
**Alternatives:**
- Regenerate from raw sources — unnecessary; passages exist and are the right input
- Rewrite biography — the text quality isn't the problem; extraction quality is
**Rationale:** The generation pipeline takes passages as input. The passages exist. What we're improving is how the LLM extracts from them.
**Trade-offs:** Quality ceiling is bounded by biography text quality. If the biography has gaps, extraction can't fill them.
**Sources:** `biographies/darwin/corpus/passages.json` (26 passages, ~2800 chars avg)
**Exploration:** quick
**Status:** captured

## D6: Prompt versioning — version constant in code

**Choice:** A `PROMPT_VERSION` string constant in `MindMapExtractor` (e.g. `"v2-multipass"`), written into `quality-latest.json` alongside the metrics. Git history provides the full prompt diff.
**Alternatives:**
- Externalized prompt template files — more flexible but adds file management for prompts tightly coupled to Java code (schema fields, entity types)
- Prompt registry with metadata — full audit trail but heavy for iterative test-suite work
**Rationale:** We're iterating prompts in a test suite, not running A/B experiments across deployments. A version constant plus git history is sufficient to correlate prompt changes with quality outcomes.
**Trade-offs:** No runtime prompt swapping. Prompt changes require code changes. Acceptable since prompts reference Java-specific types and schemas.
**Sources:** `MindMapExtractor.java` (current prompt structure)
**Exploration:** quick
**Status:** captured
