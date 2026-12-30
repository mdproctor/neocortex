package io.casehub.neocortex.mindmap.intelligence.scoring;


@FunctionalInterface
public interface ConnectomeDimension {
    DimensionScore score(ScoringContext ctx);
}
