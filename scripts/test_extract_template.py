"""Tests for extract_template.py Phase 3 extraction."""
import json
import os
import tempfile
from unittest.mock import patch

import pytest

from extract_template import (
    aggregate_patterns,
    derive_schemas,
    export_template,
    scrub_proper_nouns,
)


class TestAggregatePatterns:

    def test_aggregate_occ_emotions(self):
        corpus = {
            "memories": [
                {"enrichment": {"occ_emotions": [{"type": "distress", "intensity": 0.8}]}},
                {"enrichment": {"occ_emotions": [
                    {"type": "distress", "intensity": 0.6},
                    {"type": "hope", "intensity": 0.5},
                ]}},
            ]
        }
        result = aggregate_patterns(corpus)
        assert "distress" in result["dominant_emotions"]
        assert result["dominant_emotions"]["distress"]["frequency"] == 2
        assert abs(result["dominant_emotions"]["distress"]["avg_intensity"] - 0.7) < 0.01

    def test_aggregate_sec_bias(self):
        corpus = {
            "memories": [
                {"enrichment": {"sec_dimensions": {"relevance": 0.9, "controllability": 0.3}}},
                {"enrichment": {"sec_dimensions": {"relevance": 0.7, "controllability": 0.5}}},
            ]
        }
        result = aggregate_patterns(corpus)
        assert abs(result["sec_bias"]["relevance"] - 0.8) < 0.01
        assert abs(result["sec_bias"]["controllability"] - 0.4) < 0.01

    def test_aggregate_distortions(self):
        corpus = {
            "memories": [
                {"enrichment": {"cognitive_distortions": [
                    {"type": "all-or-nothing", "context": "relationship"},
                ]}},
                {"enrichment": {"cognitive_distortions": [
                    {"type": "all-or-nothing", "context": "work"},
                ]}},
                {"enrichment": {"cognitive_distortions": [
                    {"type": "catastrophizing", "context": "health"},
                ]}},
            ]
        }
        result = aggregate_patterns(corpus)
        assert result["dominant_distortions"]["all-or-nothing"]["frequency"] == 2
        assert result["dominant_distortions"]["catastrophizing"]["frequency"] == 1

    def test_aggregate_drive_profile(self):
        corpus = {
            "memories": [
                {"enrichment": {"drive_impacts": {"competence": 0.8, "affiliation": 0.3}}},
                {"enrichment": {"drive_impacts": {"competence": 0.6}}},
            ]
        }
        result = aggregate_patterns(corpus)
        assert abs(result["drive_profile"]["competence"] - 0.7) < 0.01
        assert abs(result["drive_profile"]["affiliation"] - 0.3) < 0.01

    def test_aggregate_action_tendencies(self):
        corpus = {
            "memories": [
                {"enrichment": {"action_tendencies": [
                    {"type": "approach", "readiness": 0.8},
                ]}},
                {"enrichment": {"action_tendencies": [
                    {"type": "approach", "readiness": 0.6},
                    {"type": "avoidance", "readiness": 0.4},
                ]}},
            ]
        }
        result = aggregate_patterns(corpus)
        assert result["action_tendencies"]["approach"]["frequency"] == 2
        assert abs(result["action_tendencies"]["approach"]["avg_readiness"] - 0.7) < 0.01
        assert result["action_tendencies"]["avoidance"]["frequency"] == 1

    def test_aggregate_caps_patterns(self):
        corpus = {
            "memories": [],
            "entity_enrichment": {
                "caps_patterns": [
                    {"situation": "threat", "nodes": {"fight": 0.8}},
                ]
            },
        }
        result = aggregate_patterns(corpus)
        assert len(result["caps_patterns"]) == 1

    def test_empty_corpus(self):
        result = aggregate_patterns({"memories": []})
        assert result["dominant_emotions"] == {}
        assert result["sec_bias"] == {}
        assert result["dominant_distortions"] == {}

    def test_missing_enrichment_fields(self):
        corpus = {"memories": [{"enrichment": {}}, {"text": "no enrichment"}]}
        result = aggregate_patterns(corpus)
        assert result["dominant_emotions"] == {}


class TestScrubProperNouns:

    def test_scrubs_person_names(self):
        schemas = [
            {"text": "Frida responds to pain through creative expression"},
            {"text": "Physical limitation can be transcended through art"},
        ]
        scrubbed = scrub_proper_nouns(schemas)
        for s in scrubbed:
            assert "Frida" not in s["text"]

    def test_preserves_generic_text(self):
        schemas = [{"text": "Under stress, situations appear as total triumph or failure"}]
        scrubbed = scrub_proper_nouns(schemas)
        assert scrubbed[0]["text"] == schemas[0]["text"]


class TestDeriveSchemas:

    def test_derive_schemas_calls_llm(self):
        aggregated = {
            "dominant_emotions": {"distress": {"frequency": 5, "avg_intensity": 0.7}},
            "sec_bias": {"relevance": 0.8},
            "dominant_distortions": {"all-or-nothing": {"frequency": 3, "contexts": ["work"]}},
            "drive_profile": {"competence": 0.7},
            "action_tendencies": {},
            "caps_patterns": [],
        }

        def mock_llm(prompt):
            return json.dumps({"schemas": [
                {"id": "s1", "schema_type": "formative",
                 "text": "Physical limitation transcended through expression",
                 "confidence": 0.85},
                {"id": "s2", "schema_type": "distortion-tendency",
                 "text": "Under stress situations appear as total triumph or failure",
                 "confidence": 0.70, "properties": {"distortionType": "all-or-nothing"}},
            ]})

        schemas = derive_schemas(aggregated, llm_fn=mock_llm)
        assert len(schemas) >= 2
        assert any(s["schema_type"] == "formative" for s in schemas)


class TestExportTemplate:

    def test_exports_valid_yaml(self):
        schemas = [
            {"id": "s1", "schema_type": "formative",
             "text": "Limitation transcended through expression",
             "confidence": 0.85, "origin": "INFERRED",
             "related_schemas": ["s2"], "properties": {}},
        ]
        disposition = {
            "axes": {"ruleFollowing": "principled", "riskAppetite": "bold"},
            "pid5_facets": {"anxiousness": 0.6},
        }

        with tempfile.NamedTemporaryFile(mode="w", suffix=".yaml", delete=False) as f:
            path = f.name

        try:
            export_template("test-template", schemas, disposition, path)
            with open(path) as f:
                import yaml
                data = yaml.safe_load(f)
            assert data is not None
            assert "cognitive-schema" in data or "cognitiveSchemas" in data or "cognitive_schemas" in data
        finally:
            os.unlink(path)
