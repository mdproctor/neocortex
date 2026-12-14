package io.casehub.neocortex.generation;

public record MetricRange(
    double mean,
    double stdDev,
    double min,
    double max,
    double coefficientOfVariation
) {}
