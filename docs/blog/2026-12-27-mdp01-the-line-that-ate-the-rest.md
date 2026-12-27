---
layout: post
title: "The Line That Ate the Rest"
date: 2026-12-27
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, parser, bugs]
---

# The Line That Ate the Rest

BioML descriptions can start on the same line as the colon:

```
@event slavery-confrontation-with-fitzroy
  description: Darwin and FitzRoy had their most explosive argument over
    slavery. FitzRoy cited a slave-owner who had asked his slaves whether
    they wished to be free.
```

The parser was capturing only the first line. Everything after the line break — the continuation lines that carry the actual substance — vanished silently into nothing. No error, no warning. The description field just came back short.

The bug was a three-line early return in `parseMultiLine()`:

```java
if (!firstValue.isEmpty()) {
    return firstValue;  // ← continuation lines never read
}
```

When text followed the colon on the same line, the method returned immediately. The continuation path only activated when the description started on the *next* line — the `description:\n  text here` format. Both formats are valid BioML. Only one worked.

![parseMultiLine control flow — before and after the fix](images/2026-12-27-parse-multiline-before-after.svg)

The fix removes the early return and seeds the `StringBuilder` with `firstValue`, so the continuation loop always runs. Three lines removed, one line changed. The kind of fix where the diff is smaller than the bug report.

What makes this interesting is not the fix — it's the silence. BioML is LLM-generated, and LLMs don't follow a consistent format for multi-line fields. Sometimes they put text after the colon. Sometimes they start on the next line. The parser handled one pattern and quietly ate the other. Every description that happened to start inline lost its continuation lines, and because the first line usually contains a reasonable sentence fragment on its own, the truncated output looked plausible. You'd read "Darwin and FitzRoy had their most explosive argument over" and not immediately notice the rest was missing.

The review also caught the same latent bug in `parsePeriod` and `parseTheme` — both parse `description` as a single-value field without calling `parseMultiLine` at all. Filed as a follow-up. The pattern is consistent: the parser was written for the next-line format first, and inline-start support was added to `parseMultiLine` but gated behind an early return that defeated it.

Silent data loss in a generation pipeline is the worst kind of bug. The output looks fine. The quality metrics don't flag it. You only notice when you read the actual text and wonder why every event description ends mid-sentence.
