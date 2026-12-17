package io.casehub.neocortex.generation.bioml;

public interface LlmMergeReviewer {

    sealed interface MergeDecision {
        record Merge(String canonicalId) implements MergeDecision {}
        record KeepBoth() implements MergeDecision {}
    }

    MergeDecision review(BiomlBlock a, BiomlBlock b);
}
