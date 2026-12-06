"""Tests for dimensional_richness.py — synthetic engrams with known grades."""

import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from dimensional_richness import (
    RICH_THRESHOLD, ADEQUATE_THRESHOLD, THIN_THRESHOLD,
    score_affect, score_occ_emotions, score_sec_appraisal,
    score_action_tendencies, score_drive_impact, score_caps_inputs,
    score_goal_system, score_relationships, score_cognitive_distortions,
    score_moral_reasoning, score_defense_mechanisms, score_theory_of_mind,
    score_cultural_context, score_sub_thoughts, score_habituation,
    score_engram, corpus_matrix,
)


def _make_engram(memories=None, nodes=None, edges=None,
                 entity_enrichments=None, subject="test"):
    return {
        "subject": subject,
        "memories": memories or [],
        "nodes": nodes or [],
        "edges": edges or [],
        "entity_enrichments": entity_enrichments or {},
    }


def _exp_memory(**kwargs):
    m = {"domain": "experience", "text": kwargs.pop("text", "A test memory.")}
    m.update(kwargs)
    return m


class TestAffect(unittest.TestCase):
    def test_rich_when_most_have_nontrivial_pad(self):
        mems = [_exp_memory(pad={"pleasure": 0.5, "arousal": 0.3, "dominance": 0.2})
                for _ in range(10)]
        result = score_affect(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_when_all_pad_trivial(self):
        mems = [_exp_memory(pad={"pleasure": 0.0, "arousal": 0.0, "dominance": 0.0})
                for _ in range(10)]
        result = score_affect(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)

    def test_adequate_when_some_have_pad(self):
        mems = ([_exp_memory(pad={"pleasure": 0.5, "arousal": 0.3, "dominance": 0.2})] * 4 +
                [_exp_memory(pad={"pleasure": 0.0, "arousal": 0.0, "dominance": 0.0})] * 6)
        result = score_affect(_make_engram(memories=mems))
        self.assertEqual(result.grade, ADEQUATE_THRESHOLD)

    def test_ignores_non_experience_memories(self):
        mems = [{"domain": "reflection", "text": "...", "pad": {"pleasure": 0.9, "arousal": 0.9, "dominance": 0.9}}
                for _ in range(10)]
        result = score_affect(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestOccEmotions(unittest.TestCase):
    def test_rich_with_many_types(self):
        types = ["joy", "distress", "pride", "shame", "fear", "hope",
                 "relief", "anger", "gratitude", "admiration", "reproach"]
        mems = [_exp_memory(occ_emotions=[{"type": t, "intensity": 0.5}])
                for t in types]
        result = score_occ_emotions(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_few_types(self):
        mems = [_exp_memory(occ_emotions=[{"type": "joy", "intensity": 0.5}])] * 2
        mems += [_exp_memory() for _ in range(8)]
        result = score_occ_emotions(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestSecAppraisal(unittest.TestCase):
    def test_rich_when_most_have_sec(self):
        sec = {"relevance": 0.8, "novelty": 0.5, "urgency": 0.3, "conduciveness": 0.6}
        mems = [_exp_memory(sec=sec) for _ in range(10)]
        result = score_sec_appraisal(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_when_none_have_sec(self):
        mems = [_exp_memory() for _ in range(10)]
        result = score_sec_appraisal(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestActionTendencies(unittest.TestCase):
    def test_rich_with_varied_tendencies(self):
        mems = [_exp_memory(action_tendencies=[
            {"type": t, "intensity": 0.5}
            for t in ["approach", "avoidance", "fight", "attending"]
        ]) for _ in range(10)]
        result = score_action_tendencies(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_all_zero_intensity(self):
        mems = [_exp_memory(action_tendencies=[
            {"type": "approach", "intensity": 0.0}
        ]) for _ in range(10)]
        result = score_action_tendencies(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestDriveImpact(unittest.TestCase):
    def test_rich_with_multi_axis(self):
        mems = [_exp_memory(drive_impact={
            "curiosity": 0.5, "competence": -0.3, "affiliation": 0.2, "autonomy": 0.4
        }) for _ in range(10)]
        result = score_drive_impact(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)


class TestCapsInputs(unittest.TestCase):
    def test_rich_with_many_active_fields(self):
        mems = [_exp_memory(caps_inputs={
            "physical_threat": 0.8, "social_threat": 0.6, "agency_denied": 0.5,
            "loss_experienced": 0.4, "reward_signal": 0.7
        }) for _ in range(10)]
        result = score_caps_inputs(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)


class TestGoalSystem(unittest.TestCase):
    def test_rich_with_goals_and_impacts(self):
        nodes = [{"subgraph_type": "goal", "status": s}
                 for s in ["active", "blocked", "completed"] * 6]
        mems = [_exp_memory(goal_impacts=[{"goal": "test", "relationship": "pursues"}])
                for _ in range(10)]
        result = score_goal_system(_make_engram(memories=mems, nodes=nodes))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_no_goals(self):
        mems = [_exp_memory() for _ in range(10)]
        result = score_goal_system(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestRelationships(unittest.TestCase):
    def test_rich_with_persons_and_bdi(self):
        nodes = [{"subgraph_type": "person"} for _ in range(6)]
        mems = [{"domain": "relationship", "text": "..."} for _ in range(12)]
        ee = {f"person_{i}": {"relationship_bdi": [{"belief": "test"}]}
              for i in range(4)}
        result = score_relationships(_make_engram(memories=mems, nodes=nodes,
                                                   entity_enrichments=ee))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_no_persons(self):
        mems = [_exp_memory() for _ in range(10)]
        result = score_relationships(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestCognitiveDistortions(unittest.TestCase):
    def test_rich_with_varied_types(self):
        types = ["all_or_nothing", "catastrophizing", "personalization",
                 "emotional_reasoning", "labelling", "overgeneralization"]
        mems = [_exp_memory(cognitive_distortions=[{"type": t, "strength": 0.5}])
                for t in types]
        mems += [_exp_memory(cognitive_distortions=[{"type": "all_or_nothing", "strength": 0.6}])
                 for _ in range(4)]
        result = score_cognitive_distortions(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_excludes_none_present(self):
        mems = [_exp_memory(cognitive_distortions=[{"type": "none_present"}])
                for _ in range(10)]
        result = score_cognitive_distortions(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestMoralReasoning(unittest.TestCase):
    def test_rich_with_moral_keywords(self):
        mems = [_exp_memory(text=f"He faced a moral dilemma about justice and duty #{i}")
                for i in range(12)]
        result = score_moral_reasoning(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_rich_with_structured_fields(self):
        foundations = ["care", "fairness", "loyalty", "authority"]
        mems = [_exp_memory(moral_reasoning=[
            {"foundation": f, "direction": "uphold", "strength": 0.7, "reasoning": "test"}
        ]) for f in foundations for _ in range(2)]
        result = score_moral_reasoning(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_without_keywords(self):
        mems = [_exp_memory(text="She walked to the market and bought apples.")
                for _ in range(10)]
        result = score_moral_reasoning(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestDefenseMechanisms(unittest.TestCase):
    def test_rich_with_defense_keywords(self):
        texts = [
            "She used sublimation to channel her pain into art.",
            "He engaged in denial about the severity.",
            "Projection of his fears onto others.",
            "Rationalization of the decision.",
            "Displacement of anger toward a safer target.",
            "Intellectualization of the trauma.",
            "Repression of the memory.",
            "Compartmentalization of the experience.",
        ]
        mems = [_exp_memory(text=t) for t in texts]
        result = score_defense_mechanisms(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_rich_with_structured_fields(self):
        types = ["sublimation", "denial", "projection", "displacement", "intellectualization"]
        mems = [_exp_memory(defense_mechanisms=[
            {"type": t, "strength": 0.7, "trigger": "pain", "protected_from": "rage"}
        ]) for t in types]
        result = score_defense_mechanisms(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)


class TestTheoryOfMind(unittest.TestCase):
    def test_rich_with_tom_and_bdi(self):
        ee = {f"entity_{i}": {
            "theory_of_mind": [{"belief": "test"}],
            "relationship_bdi": [{"belief": "test"}],
        } for i in range(6)}
        result = score_theory_of_mind(_make_engram(entity_enrichments=ee))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_rich_with_structured_fields(self):
        mems = [_exp_memory(theory_of_mind=[
            {"target": f"person_{i}", "attribution": "thought X",
             "accuracy": "accurate", "confidence": 0.8}
        ]) for i in range(10)]
        result = score_theory_of_mind(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_nothing(self):
        result = score_theory_of_mind(_make_engram())
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestCulturalContext(unittest.TestCase):
    def test_rich_with_keywords_and_nodes(self):
        mems = [_exp_memory(text=f"The cultural revolution changed society #{i}")
                for i in range(20)]
        nodes = [{"subgraph_type": "concept"} for _ in range(5)] + \
                [{"subgraph_type": "organisation"} for _ in range(3)]
        result = score_cultural_context(_make_engram(memories=mems, nodes=nodes))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_rich_with_structured_fields(self):
        stances = ["conforming", "resisting", "conflicted", "unaware"]
        mems = [_exp_memory(cultural_context=[
            {"norm_type": "expectation", "description": "test",
             "subject_stance": s}
        ]) for s in stances for _ in range(3)]
        result = score_cultural_context(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)


class TestSubThoughts(unittest.TestCase):
    def test_rich_with_varied_types(self):
        mems = [_exp_memory(sub_thoughts=[
            {"type": "affect-observation", "text": "..."},
            {"type": "causal-inference", "text": "..."},
            {"type": "evaluative", "text": "..."},
            {"type": "intention", "text": "..."},
            {"type": "self-reflection", "text": "..."},
        ]) for _ in range(10)]
        result = score_sub_thoughts(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_no_subthoughts(self):
        mems = [_exp_memory() for _ in range(10)]
        result = score_sub_thoughts(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)


class TestHabituation(unittest.TestCase):
    def test_rich_with_trajectory(self):
        mems = ([_exp_memory(habituation={"novelty": "habituated", "habituation_score": 0.8})] * 4 +
                [_exp_memory(habituation={"novelty": "familiar", "habituation_score": 0.4})] * 3 +
                [_exp_memory(habituation={"novelty": "novel", "habituation_score": 0.1})] * 3)
        result = score_habituation(_make_engram(memories=mems))
        self.assertEqual(result.grade, RICH_THRESHOLD)

    def test_thin_with_no_habituation(self):
        mems = [_exp_memory() for _ in range(10)]
        result = score_habituation(_make_engram(memories=mems))
        self.assertEqual(result.grade, THIN_THRESHOLD)

    def test_adequate_without_full_trajectory(self):
        mems = ([_exp_memory(habituation={"novelty": "familiar", "habituation_score": 0.4})] * 5 +
                [_exp_memory(habituation={"novelty": "novel", "habituation_score": 0.1})] * 5)
        result = score_habituation(_make_engram(memories=mems))
        self.assertEqual(result.grade, ADEQUATE_THRESHOLD)


class TestScoreEngram(unittest.TestCase):
    def test_summary_counts(self):
        mems = [_exp_memory() for _ in range(10)]
        report = score_engram(_make_engram(memories=mems))
        self.assertEqual(report.summary["total"], 15)
        self.assertEqual(
            report.summary["rich"] + report.summary["adequate"] + report.summary["thin"],
            15)


class TestCorpusMatrix(unittest.TestCase):
    def test_produces_matrix_from_directory(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            for name in ("alpha", "beta"):
                subdir = os.path.join(tmpdir, name)
                os.makedirs(subdir)
                mems = [_exp_memory(
                    pad={"pleasure": 0.5, "arousal": 0.3, "dominance": 0.2},
                    occ_emotions=[{"type": "joy", "intensity": 0.5}],
                ) for _ in range(10)]
                engram = _make_engram(memories=mems, subject=name)
                with open(os.path.join(subdir, "engram.json"), "w") as f:
                    json.dump(engram, f)

            result = corpus_matrix(tmpdir)
            self.assertIn("Alpha", result["subjects"])
            self.assertIn("Beta", result["subjects"])
            self.assertEqual(len(result["dimensions"]), 15)
            self.assertIn("matrix", result)


if __name__ == "__main__":
    unittest.main()
