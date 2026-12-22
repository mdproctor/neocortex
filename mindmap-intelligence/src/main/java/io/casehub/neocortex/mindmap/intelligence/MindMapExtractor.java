package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.cognitive.index.CognitiveDefaults;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.cognitive.index.ExtractionBiasDefaults;
import io.casehub.neocortex.mindmap.AnnotatedPassage;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.EdgeTypeDefinition;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeOwnership;
import io.casehub.neocortex.mindmap.AgentScopedMindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeActivity;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.ResolvedEntity;
import io.casehub.neocortex.mindmap.SchemaField;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSessionConfig;
import io.casehub.platform.api.identity.PrincipalId;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@Singleton
public class MindMapExtractor {

    private static final Logger LOG = Logger.getLogger(MindMapExtractor.class.getName());
    private static final int MAX_CONTEXT_NODES = 20;
    public static final  String PROMPT_VERSION = "v2-multipass";
    private static final String STRUCTURE_PROMPT = """
                                                   You are a knowledge graph structure extraction agent. Given a text passage \
                                                   and existing graph context, extract ENTITIES and RELATIONSHIPS.
                                                   
                                                   Your primary goal is CONNECTIVITY: every entity MUST connect to at least one \
                                                   other entity via a relationship. An isolated entity with no relationships is \
                                                   a failure.
                                                   
                                                   Respond with a JSON object:
                                                   {
                                                     "entities": [
                                                       {"name": "...", "type": "PERSON|PROJECT|RESEARCH_AREA|ORGANISATION|CONCEPT|GENERAL|PLACE|ACTIVITY", \
                                                   "confidence": "STATED|INFERRED|SPECULATED"}
                                                     ],
                                                     "relationships": [
                                                       {"source": "entity name", "target": "entity name", "type": "relationship-type", \
                                                   "confidence": "STATED|INFERRED|SPECULATED"}
                                                     ],
                                                     "mentions": [
                                                       {"entity": "canonical entity name", "surface": "exact text", "index": 0}
                                                     ]
                                                   }
                                                   
                                                   Rules:
                                                   - Extract entities and relationships explicitly or strongly implied in the text
                                                   - EVERY entity MUST have at least one relationship. If you cannot find a \
                                                   relationship for an entity, do not extract it
                                                   - Create cross-type relationships: person→concept (influenced-by), \
                                                   person→project (created, contributed-to), person→place (lived-in, visited), \
                                                   person→organisation (member-of), person→goal (pursues)
                                                   - Use existing graph context to avoid duplicates
                                                   - Use recently mentioned entities to resolve pronouns
                                                   - Report every mention (including pronouns and definite descriptions)
                                                   - Respond with valid JSON only""";
    private static final String ENRICHMENT_PROMPT = """
                                                    You are a knowledge graph enrichment agent. Given a text passage and a list \
                                                    of entities already extracted from it, extract PROPERTIES, AFFECT, and \
                                                    COGNITIVE CONTENT for each entity.
                                                    
                                                    Respond with a JSON object:
                                                    {
                                                      "enrichments": [
                                                        {"entity": "canonical name", \
                                                    "properties": {"key": "value"}, \
                                                    "pad": {"pleasure": ..., "arousal": ..., "dominance": ...}, \
                                                    "cognitiveKind": "belief|intention|prediction|judgment|fear|desire|null"}
                                                      ],
                                                      "contradictions": [
                                                        {"entity": "name", "property": "...", "existing": "old", "extracted": "new", \
                                                    "explanation": "why they conflict"}
                                                      ],
                                                      "cognitive_entities": [
                                                        {"name": "...", "type": "BELIEF|INTENTION|PREDICTION|JUDGMENT|FEAR|DESIRE", \
                                                    "properties": {"key": "value"}, \
                                                    "confidence": "STATED|INFERRED|SPECULATED", \
                                                    "holder": "entity name that holds this belief/intention/etc"}
                                                      ]
                                                    }
                                                    
                                                    Rules:
                                                    - For each entity, extract all observable properties from the text
                                                    - Include PAD (pleasure, arousal, dominance in [-1, 1]) only when the text \
                                                    conveys how the subject feels about the entity. Omit for neutral mentions.
                                                    - Extract cognitive content (beliefs, intentions, predictions, judgments, \
                                                    fears, desires) as separate cognitive_entities linked to their holder
                                                    - Flag contradictions when extracted facts conflict with existing graph data
                                                    - Respond with valid JSON only""";
    private static final String SYNTHESIS_PROMPT  = """
                                                    You are a knowledge graph synthesis agent. Below is a list of entities \
                                                    extracted from a biographical text, grouped by type. Identify RELATIONSHIPS \
                                                    between entities that were not connected during per-passage extraction.
                                                    
                                                    Focus on:
                                                    - Mentor/student, collaborator, rival, friend relationships
                                                    - Influence chains (person influenced-by concept, concept derived-from project)
                                                    - Temporal connections (events that enabled or blocked other events)
                                                    - Organisational affiliations
                                                    
                                                    Respond with a JSON object:
                                                    {
                                                      "entities": [],
                                                      "relationships": [
                                                        {"source": "entity name", "target": "entity name", "type": "relationship-type", \
                                                    "confidence": "INFERRED"}
                                                      ],
                                                      "mentions": []
                                                    }
                                                    
                                                    Only include relationships you are confident about based on the entity \
                                                    names, types, and your knowledge of the subject. Do not fabricate \
                                                    relationships without reasonable basis.""";

    private static final int MAX_SYNTHESIS_ENTITIES = 500;

    private static final String MEMORY_PROMPT = """
            You are a biographical memory extraction agent. Extract MEMORIES from the passage — \
            structured records of experiences, relationships, and reflections.

            Use ONLY the canonical entity names provided. Do not abbreviate or alter names.

            For each memory:
            - text: summarised memory (1-2 sentences capturing the key experience)
            - domain: one of:
              * "experience" — something the subject experienced, observed, did, or the outcome \
            of an action. Events with emotional content are experiences, not moods.
              * "relationship" — a change or event in a relationship between two people. \
            Include quality_signal (POSITIVE/NEGATIVE/NEUTRAL), other_agent, and \
            trust_trajectory (increasing/stable/decreasing).
              * "reflection" — a synthesised insight, belief, or realisation that goes beyond \
            factual content
            - event_type: observation | action | outcome | formative-experience
            - subject: entity this memory is about (use canonical name)
            - period: approximate date or year
            - related_entities: other entities involved (list of canonical names)

            For formative experiences (events that shaped personality, coping style, worldview):
            - developmental_period: childhood | adolescence | early_adulthood | adulthood
            - situation_types: comma-separated CAPS situation types
            - salience_multiplier: 0.5-2.0 (traumatic=1.5-2.0, formative=1.0-1.5, routine=0.5-1.0)

            When a passage describes a RELATIONSHIP change, create BOTH an experience memory \
            and a relationship memory.

            Extract aggressively — a rich passage should produce 10-20 memories. Distinct events, \
            observations, reflections, and relationship changes each get their own memory.

            Respond with JSON only: {"memories": [...]}""";

    private static final String SYSTEM_PROMPT = """
                                                You are a knowledge graph extraction agent. Given a conversation turn \
                                                and existing graph context, extract entities and relationships.
                                                
                                                Respond with a JSON object:
                                                {
                                                  "entities": [
                                                    {"name": "...", "type": "PERSON|PROJECT|RESEARCH_AREA|ORGANISATION|CONCEPT|GENERAL|BELIEF|INTENTION|PREDICTION|JUDGMENT|FEAR|DESIRE", \
                                                "properties": {"key": "value"}, "confidence": "STATED|INFERRED|SPECULATED", \
"pad": {"pleasure": ..., "arousal": ..., "dominance": ...}}
                                                  ],
                                                  "relationships": [
                                                    {"source": "entity name", "target": "entity name", "type": "relationship-type", \
                                                "confidence": "STATED|INFERRED|SPECULATED"}
                                                  ],
                                                  "contradictions": [
                                                    {"entity": "name", "property": "edge-or-property", "existing": "old value", \
                                                "extracted": "new value", "explanation": "why they conflict"}
                                                  ],
                                                  "mentions": [
                                                    {"entity": "canonical entity name", "surface": "exact text as it appears", "index": 0}
                                                  ]
                                                }
                                                
                                                Rules:
                                                - Extract entities and relationships explicitly or strongly implied in the conversation
                                                - RELATIONSHIP EXTRACTION IS CRITICAL: every entity should have at least one \
                                                relationship edge. Isolated entities reduce graph utility.
                                                - Create cross-type relationships: person→concept (influenced-by), \
                                                person→project (created, contributed-to), activity→place (at), \
                                                person→goal (pursues, enables, blocks)
                                                - Use the existing graph context to avoid creating duplicates
                                                - Use recently mentioned entities to resolve pronouns
                                                - Flag contradictions when extracted facts conflict with existing graph
                                                - For cognitive content (beliefs, intentions, predictions, judgments, fears, desires), \
                                                classify by the PRIMARY cognitive aspect
                                                - For each entity, list every mention in the text (including pronouns and \
                                                definite descriptions). Report the exact surface form and the canonical entity \
                                                name. Number mentions in text order starting from 0.
                                                - For each entity, if the text conveys how the subject feels about it \
                                                (affection, fear, admiration, discomfort, etc.), include "pad" with pleasure, \
                                                arousal, and dominance in [-1, 1]. Omit "pad" for neutral mentions where \
                                                no affect is expressed.
                                                - Respond with valid JSON only""";

    private static final Set<String> COMMON_WORDS = Set.of(
        "The", "A", "An", "I", "We", "He", "She", "It", "They",
        "This", "That", "These", "Those", "My", "Your", "His", "Her",
        "Its", "Our", "Their", "And", "But", "Or", "So", "If", "When",
        "Where", "How", "What", "Who", "Which", "Not", "No", "Yes",
        "Also", "Just", "Now", "Then", "Here", "There");
    private static final Set<String> COGNITIVE_TYPES = Set.of(
            "belief", "intention", "prediction", "judgment", "fear", "desire");

    static String resolveSubgraphType(String normalizedType) {
        if (COGNITIVE_TYPES.contains(normalizedType)) {return SubgraphTypes.COGNITIVE;}
        return normalizedType;
    }


    private final MindMapStore store;
    private final Instance<AgentProvider> agentProviderInstance;
    private final TypeRegistry typeRegistry;
    private final Map<String, Map<String, String>> subgraphCache = new ConcurrentHashMap<>();
    private final FuzzyNodeResolver                fuzzyResolver;
    /** Per-principal extraction bias; null when no cognitive profiles are deployed. */
    private final EffectiveCognitiveDefaults       effectiveDefaults;
    private volatile java.time.Clock clock = java.time.Clock.systemUTC();


    @Inject
    public MindMapExtractor(MindMapStore store, Instance<AgentProvider> agentProviderInstance,
                            Instance<TypeRegistry> typeRegistryInstance,
                            Instance<FuzzyNodeResolver> fuzzyResolverInstance,
                            Instance<EffectiveCognitiveDefaults> effectiveDefaultsInstance) {
        this.store                 = store;
        this.agentProviderInstance = agentProviderInstance;
        this.typeRegistry          = typeRegistryInstance.isResolvable() ? typeRegistryInstance.get() : null;
        this.fuzzyResolver         = fuzzyResolverInstance.isResolvable() ? fuzzyResolverInstance.get() : null;
        this.effectiveDefaults     = effectiveDefaultsInstance.isResolvable() ? effectiveDefaultsInstance.get() : null;
    }

    MindMapExtractor(MindMapStore store, Instance<AgentProvider> agentProviderInstance) {
        this(store, agentProviderInstance, (TypeRegistry) null, (EffectiveCognitiveDefaults) null);
    }

    MindMapExtractor(MindMapStore store, Instance<AgentProvider> agentProviderInstance,
                     TypeRegistry typeRegistry) {
        this(store, agentProviderInstance, typeRegistry, (EffectiveCognitiveDefaults) null);
    }

    MindMapExtractor(MindMapStore store, Instance<AgentProvider> agentProviderInstance,
                     TypeRegistry typeRegistry, EffectiveCognitiveDefaults effectiveDefaults) {
        this.store                 = store;
        this.agentProviderInstance = agentProviderInstance;
        this.typeRegistry          = typeRegistry;
        this.fuzzyResolver         = null;
        this.effectiveDefaults     = effectiveDefaults;
    }

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    /**
     * The principal's {@link ExtractionBiasDefaults} (derived from its cognitive-function profile by
     * {@code CognitiveDerivationEngine.deriveExtractionBias}), or neutral 1.0 / 1.0.
     */
    ExtractionBiasDefaults extractionBiasFor(String tenantId, PrincipalId principalId) {
        if (effectiveDefaults == null || principalId == null) {return ExtractionBiasDefaults.defaults();}
        try {
            CognitiveDefaults d = effectiveDefaults.forAgentOrDefaults(tenantId, principalId.id());
            return d.extractionBias() != null ? d.extractionBias() : ExtractionBiasDefaults.defaults();
        } catch (RuntimeException e) {
            return ExtractionBiasDefaults.defaults();
        }
    }

    /**
     * Encoding weight for content the source did not state outright. Explicit (STATED) content and
     * UNKNOWN origins keep their origin default; INFERRED and SPECULATED content is scaled by the
     * principal's bias and capped at 1. This follows the idea that what an observer attends to
     * shapes what it encodes and how firmly (schema-driven encoding, Bartlett 1932; selective
     * attention, Broadbent 1958). Applying the bias as a multiplier on the origin default is a
     * design heuristic.
     */
    static Confidence biasedConfidence(ConfidenceOrigin origin, double bias, Instant now) {
        if (origin != ConfidenceOrigin.INFERRED && origin != ConfidenceOrigin.SPECULATED) {
            return MindMapConfidenceDefaults.forOrigin(origin, now);
        }
        double value = Math.max(0.0, Math.min(1.0, MindMapConfidenceDefaults.defaultValue(origin) * bias));
        return origin == ConfidenceOrigin.INFERRED ? Confidence.inferred(value, now) : Confidence.speculated(value, now);
    }

    /** Cognitive kinds whose content is affect: weighted by affect sensitivity. */
    private static final Set<String> AFFECTIVE_KINDS = Set.of("fear", "desire");


    /**
     * Parses for a <b>host or tenant-level caller</b> (no agent): the graph context sent to the model
     * is tenant-wide. When the extraction is for one agent, use
     * {@link #parse(String, String, List, PrincipalId)} so the context holds only what that agent may see.
     */
    public ParsedExtraction parse(String conversationText, String tenantId,
                                  List<String> recentEntityNames) {
        return parse(conversationText, tenantId, recentEntityNames, null);
    }

    /**
     * Parses on behalf of {@code principalId}. For an agent principal the graph context sent to the
     * model is read through that agent's view (its own nodes, those shared with it, and those the host
     * marked public), so another agent's private nodes and edges never reach this agent's extraction.
     * With a null or non-agent principal the context is tenant-wide (host and tenant-level callers).
     */
    public ParsedExtraction parse(String conversationText, String tenantId,
                                  List<String> recentEntityNames, PrincipalId principalId) {
        if (conversationText == null || conversationText.isBlank()) {return null;}
        if (agentProviderInstance.isUnsatisfied()) {return null;}

        String agentId = agentIdOf(principalId);
        MindMapStore view = agentId != null
                ? io.casehub.neocortex.mindmap.AgentScopedMindMapStore.forAgent(store, agentId)
                : store;
        Map<String, List<MindMapEdge>> context =
                retrieveContext(view, conversationText, tenantId, recentEntityNames);
        String userPrompt  = buildUserPrompt(view, conversationText, context, recentEntityNames, tenantId);
        String llmResponse = invokeLlm(SYSTEM_PROMPT, userPrompt);
        if (llmResponse == null) {return null;}

        return ExtractionJsonParser.parse(llmResponse);
    }

    public ParsedExtraction parseStructure(AnnotatedPassage annotated, String tenantId) {
        if (annotated == null || annotated.originalText().isBlank()) {return null;}
        if (agentProviderInstance.isUnsatisfied()) {return null;}

        String enrichedText = buildAnnotatedPrompt(annotated);
        List<String> recentEntityNames = annotated.trieMatches().stream()
                                                  .map(ResolvedEntity::entityName).toList();
        Map<String, List<MindMapEdge>> context =
                retrieveContext(store, enrichedText, tenantId, recentEntityNames);
        String userPrompt = buildUserPrompt(store, enrichedText, context, recentEntityNames, tenantId);
        String llmResponse = invokeLlm(STRUCTURE_PROMPT, userPrompt);
        if (llmResponse == null) {return null;}
        return ExtractionJsonParser.parse(llmResponse);
    }

    public EnrichmentResult parseEnrichment(String passageText, List<String> entityNames,
                                            String tenantId) {
        if (passageText == null || passageText.isBlank()) {return null;}
        if (agentProviderInstance.isUnsatisfied()) {return null;}

        var sb = new StringBuilder();
        sb.append("Text passage:\n").append(passageText).append("\n\n");
        sb.append("Entities extracted from this passage:\n");
        for (String name : entityNames) {
            sb.append("- ").append(name);
            MindMapNode node = store.resolveNode(name, null, tenantId);
            if (node != null && !node.properties().isEmpty()) {
                sb.append(" (current properties: ");
                node.properties().forEach((k, v) -> sb.append(k).append("=").append(v).append(", "));
                sb.setLength(sb.length() - 2);
                sb.append(")");
            }
            sb.append("\n");
        }

        if (typeRegistry != null) {
            Map<String, Map<String, SchemaField>> schemas = new LinkedHashMap<>();
            for (String name : entityNames) {
                MindMapNode node = store.resolveNode(name, null, tenantId);
                if (node != null && node.subgraphType() != null) {
                    String type = node.property("cognitiveKind").orElse(node.subgraphType());
                    schemas.computeIfAbsent(type, t -> typeRegistry.schemaFor(t, tenantId));
                }
            }
            String hint = buildSchemaHint(schemas);
            if (!hint.isEmpty()) {sb.append('\n').append(hint);}
        }

        String llmResponse = invokeLlm(ENRICHMENT_PROMPT, sb.toString());
        if (llmResponse == null) {return null;}
        return EnrichmentJsonParser.parse(llmResponse);
    }

    public ParsedExtraction parseSynthesis(Map<String, List<String>> entitiesByType,
                                           String subjectName, String tenantId) {
        if (entitiesByType.isEmpty()) {return null;}
        if (agentProviderInstance.isUnsatisfied()) {return null;}

        var sb = new StringBuilder();
        sb.append("Subject: ").append(subjectName).append("\n\n");
        sb.append("Entities extracted from the biographical text:\n");
        int count = 0;
        for (var entry : entitiesByType.entrySet()) {
            sb.append("\n## ").append(entry.getKey().toUpperCase()).append("\n");
            for (String name : entry.getValue()) {
                if (count >= MAX_SYNTHESIS_ENTITIES) {break;}
                sb.append("- ").append(name).append("\n");
                count++;
            }
            if (count >= MAX_SYNTHESIS_ENTITIES) {break;}
        }

        List<EdgeTypeDefinition> edgeTypes = store.registeredEdgeTypes();
        if (!edgeTypes.isEmpty()) {
            sb.append("\nRegistered relationship types (prefer these):\n");
            for (EdgeTypeDefinition def : edgeTypes) {
                sb.append("- ").append(def.canonical()).append("\n");
            }
        }

        String llmResponse = invokeLlm(SYNTHESIS_PROMPT, sb.toString());
        if (llmResponse == null) {return null;}
        return ExtractionJsonParser.parse(llmResponse);
    }


    public ExtractionResult apply(ParsedExtraction parsed, String tenantId) {
        return apply(parsed, tenantId, null);
    }

    public ExtractionResult apply(ParsedExtraction parsed, String tenantId,
                                  PrincipalId principalId) {
        return applyExtraction(parsed, tenantId, principalId);
    }


    public ExtractionResult extract(String conversationText, String tenantId) {
        return extract(conversationText, tenantId, List.of());
    }

    public ExtractionResult extract(String conversationText, String tenantId,
                                     List<String> recentEntityNames) {
        ParsedExtraction parsed = parse(conversationText, tenantId, recentEntityNames);
        if (parsed == null) {return ExtractionResult.EMPTY;}
        return apply(parsed, tenantId);
    }

    private Map<String, List<MindMapEdge>> retrieveContext(MindMapStore store,
                                                            String conversationText,
                                                            String tenantId,
                                                            List<String> recentEntityNames) {
        Map<String, List<MindMapEdge>> context = new LinkedHashMap<>();

        for (String name : recentEntityNames) {
            MindMapNode node = store.resolveNode(name, null, tenantId);
            if (node != null) {
                context.put(node.id(), store.neighbors(node.id(), tenantId));
            }
        }

        for (String term : extractCandidateTerms(conversationText)) {
            if (context.size() >= MAX_CONTEXT_NODES) break;
            List<MindMapNode> hits = store.search(
                MindMapQuery.of(tenantId, 5).withText(term));
            for (MindMapNode node : hits) {
                context.computeIfAbsent(node.id(), id -> store.neighbors(id, tenantId));
            }
        }
        return context;
    }

    List<String> extractCandidateTerms(String text) {
        List<String> terms = new ArrayList<>();
        String[] words = text.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            String clean = word.replaceAll("[^a-zA-Z0-9'-]", "");
            if (clean.isEmpty()) continue;
            if (Character.isUpperCase(clean.charAt(0)) && !COMMON_WORDS.contains(clean)) {
                if (!current.isEmpty()) current.append(' ');
                current.append(clean);
            } else {
                if (!current.isEmpty()) {
                    terms.add(current.toString());
                    current.setLength(0);
                }
            }
        }
        if (!current.isEmpty()) terms.add(current.toString());
        return terms;
    }

    private String buildUserPrompt(MindMapStore store, String conversationText,
                                    Map<String, List<MindMapEdge>> context,
                                    List<String> recentEntityNames,
                                    String tenantId) {
        var sb = new StringBuilder();
        sb.append("Conversation:\n").append(conversationText).append("\n\n");

        if (!context.isEmpty()) {
            sb.append("Existing graph context:\n");
            for (var entry : context.entrySet()) {
                MindMapNode node = store.getNode(entry.getKey(), tenantId);
                if (node == null) continue;
                sb.append("- ").append(node.name());
                sb.append(" (confidence: ").append(String.format("%.2f", node.confidence().value()));
                if (!node.traits().isEmpty()) {
                    sb.append(", traits: ").append(String.join(", ", node.traits()));
                }
                sb.append(")\n");
                for (MindMapEdge edge : entry.getValue()) {
                    sb.append("  ");
                    if (edge.sourceNodeId().equals(node.id())) {
                        sb.append("→ ").append(edge.edgeType()).append(" → ");
                        MindMapNode target = store.getNode(edge.targetNodeId(), tenantId);
                        sb.append(target != null ? target.name() : edge.targetNodeId());
                    } else {
                        sb.append("← ").append(edge.edgeType()).append(" ← ");
                        MindMapNode source = store.getNode(edge.sourceNodeId(), tenantId);
                        sb.append(source != null ? source.name() : edge.sourceNodeId());
                    }
                    sb.append(" [").append(edge.confidence().origin()).append("]\n");
                }
            }
            sb.append('\n');
        }

        if (!recentEntityNames.isEmpty()) {
            sb.append("Recently mentioned entities:\n");
            sb.append(String.join(", ", recentEntityNames)).append("\n");
        }

        if (typeRegistry != null) {
            Map<String, Map<String, SchemaField>> schemas = new LinkedHashMap<>();
            Set<String> contextTypes = new HashSet<>();
            for (var entry : context.entrySet()) {
                MindMapNode node = store.getNode(entry.getKey(), tenantId);
                if (node != null && node.subgraphType() != null) {
                    String type = node.property("cognitiveKind").orElse(node.subgraphType());
                    contextTypes.add(type);
                }
            }
            for (String type : contextTypes) {
                Map<String, SchemaField> schema = typeRegistry.schemaFor(type, tenantId);
                if (!schema.isEmpty()) {
                    schemas.put(type, schema);
                }
            }
            String schemaHint = buildSchemaHint(schemas);
            if (!schemaHint.isEmpty()) {
                sb.append(schemaHint);
            }
        }

        List<EdgeTypeDefinition> edgeTypes = store.registeredEdgeTypes();
        if (!edgeTypes.isEmpty()) {
            sb.append("\nRegistered relationship types (prefer these):\n");
            for (EdgeTypeDefinition def : edgeTypes) {
                sb.append("- ").append(def.canonical());
                if (!def.aliases().isEmpty()) {
                    sb.append(" (aliases: ").append(String.join(", ", def.aliases())).append(")");
                }
                sb.append("\n");
            }
        }

        return sb.toString();
    }

    private static String buildAnnotatedPrompt(AnnotatedPassage annotated) {
        var sb = new StringBuilder();
        sb.append(annotated.originalText()).append("\n\n");

        if (!annotated.trieMatches().isEmpty()) {
            sb.append("KNOWN ENTITIES IN THIS PASSAGE:\n");
            for (var entity : annotated.trieMatches()) {
                sb.append("- \"").append(entity.surfaceForm())
                  .append("\" → ").append(entity.entityName())
                  .append(" [id: ").append(entity.entityId()).append("]\n");
            }
            sb.append("\n");
        }

        if (!annotated.jwCandidates().isEmpty()) {
            sb.append("POSSIBLE ENTITY MATCHES (disambiguate):\n");
            for (var candidate : annotated.jwCandidates()) {
                sb.append("- \"").append(candidate.unmatchedText())
                  .append("\" might be ").append(candidate.entityName())
                  .append(" (similarity: ")
                  .append(String.format("%.2f", candidate.jwSimilarity()))
                  .append(")\n");
            }
            sb.append("\n");
        }

        if (!annotated.coOccurrenceEntityIds().isEmpty()) {
            sb.append("RECENTLY MENTIONED ENTITIES: ");
            sb.append(String.join(", ", annotated.coOccurrenceEntityIds()));
            sb.append("\n\n");
        }

        return sb.toString();
    }


    static String buildSchemaHint(Map<String, Map<String, SchemaField>> schemas) {
        if (schemas.isEmpty()) return "";
        var sb = new StringBuilder();
        sb.append("Known type schemas:\n");
        for (var entry : schemas.entrySet()) {
            sb.append("  ").append(entry.getKey()).append(": {");
            var fields = new ArrayList<String>();
            for (var field : entry.getValue().values()) {
                var desc = new StringBuilder(field.name()).append(": ").append(field.type());
                var qualifiers = new ArrayList<String>();
                if (field.required()) qualifiers.add("required");
                if (field.collection()) qualifiers.add("collection");
                if (!qualifiers.isEmpty()) {
                    desc.append(" (").append(String.join(", ", qualifiers)).append(")");
                }
                if (field.enumValues() != null && !field.enumValues().isEmpty()) {
                    desc.append(" [").append(String.join(", ", field.enumValues())).append("]");
                }
                if (field.description() != null) {
                    desc.append(" — ").append(field.description());
                }
                fields.add(desc.toString());
            }
            sb.append(String.join(", ", fields));
            sb.append("}\n");
        }
        sb.append("\nExtract all observed properties, including those not listed in known schemas.\n");
        return sb.toString();
    }

    private ExtractionResult applyExtraction(ParsedExtraction parsed, String tenantId,
                                             PrincipalId principalId) {
        List<ExtractedEntity>       entities      = new ArrayList<>();
        List<ExtractedRelationship> relationships = new ArrayList<>();
        List<String>                entityNames   = new ArrayList<>();
        Map<String, String>         nameToNodeId  = new HashMap<>();

        List<NodeInput> newNodeInputs    = new ArrayList<>();
        List<Integer>   newEntityIndices = new ArrayList<>();
        ExtractionBiasDefaults bias      = extractionBiasFor(tenantId, principalId);
        Instant                now       = clock.instant();
        // Extraction for one agent reads and writes that agent's graph: it resolves names among the nodes
        // the agent may see (its own and the public ones) and updates only its own. A same-named node of
        // another agent, or one with no owner, is not found; the agent gets its own node instead. A public
        // node is referred to (edges can end at it) but not rewritten with one agent's properties or
        // feelings. With no agent principal this is a tenant-level extraction over the whole graph.
        String       agentId = agentIdOf(principalId);
        MindMapStore view    = agentId != null ? AgentScopedMindMapStore.forAgent(store, agentId) : store;

        for (int i = 0; i < parsed.entities().size(); i++) {
            ParsedEntity pe             = parsed.entities().get(i);
            String       normalizedType = normalizeType(pe.type());
            String       sgType         = resolveSubgraphType(normalizedType);
            String       sgId           = agentId != null && SubgraphTypes.COGNITIVE.equals(sgType)
                                          ? SubgraphUtils.ensureNamedSubgraph(store, "cognitive-" + agentId, sgType, tenantId)
                                          : findOrCreateSubgraph(sgType, tenantId);

            Map<String, String> nodeProps = pe.properties() != null
                                            ? new HashMap<>(pe.properties()) : new HashMap<>();
            if (COGNITIVE_TYPES.contains(normalizedType)) {
                nodeProps.put("cognitiveKind", normalizedType);
            }

            MindMapNode existing = view.resolveNode(pe.name(), null, tenantId);

            if (existing != null) {
                nameToNodeId.put(pe.name(), existing.id());
                entityNames.add(pe.name());
                entities.add(new ExtractedEntity(existing.id(), pe.name(), false, sgType, nodeProps));
                if (agentId != null && !NodeOwnership.ownedBy(existing, agentId)) {
                    continue;   // a public node: referred to, not rewritten
                }
                // A re-mention is a re-observation: it refreshes the node's decay reference and
                // adds to its storage strength (see NodeActivity / UseDependentConfidenceDecay).
                Map<String, String> updateProps = new HashMap<>(nodeProps);
                updateProps.putAll(NodeActivity.observed(existing, now).propertiesToSet());
                store.updateNode(existing.id(),
                                 new NodeUpdate(null, null,
                                                null, null, null, null, null, null,
                                                pe.pleasure(), pe.arousal(), pe.dominance(),
                                                updateProps, null), tenantId);
            } else {
                double nodeBias = AFFECTIVE_KINDS.contains(normalizedType) ? bias.affectSensitivity() : 1.0;
                newNodeInputs.add(new NodeInput(
                        pe.name(), sgId,
                        biasedConfidence(pe.origin(), nodeBias, now),
                        "llm-extraction", null, null, null, null,
                        pe.pleasure(), pe.arousal(), pe.dominance(),
                        nodeProps, principalId, null));
                newEntityIndices.add(i);
            }
        }

        List<String> newNodeIds = store.addNodes(newNodeInputs, tenantId);
        for (int j = 0; j < newNodeIds.size(); j++) {
            int          entityIdx      = newEntityIndices.get(j);
            ParsedEntity pe             = parsed.entities().get(entityIdx);
            String       normalizedType = normalizeType(pe.type());
            String       sgType         = resolveSubgraphType(normalizedType);
            Map<String, String> nodeProps = pe.properties() != null
                                            ? new HashMap<>(pe.properties()) : new HashMap<>();
            if (COGNITIVE_TYPES.contains(normalizedType)) {
                nodeProps.put("cognitiveKind", normalizedType);
            }
            nameToNodeId.put(pe.name(), newNodeIds.get(j));
            entityNames.add(pe.name());
            entities.add(new ExtractedEntity(newNodeIds.get(j), pe.name(), true, sgType, nodeProps));
        }

        List<EdgeInput>          edgeInputs         = new ArrayList<>();
        List<ParsedRelationship> validRelationships = new ArrayList<>();
        for (ParsedRelationship pr : parsed.relationships()) {
            String sourceId = resolveNodeId(view, pr.source(), nameToNodeId, tenantId);
            String targetId = resolveNodeId(view, pr.target(), nameToNodeId, tenantId);
            if (sourceId != null && targetId != null) {
                edgeInputs.add(new EdgeInput(
                        sourceId, targetId, pr.type(),
                        biasedConfidence(pr.origin(), bias.relationshipBias(), now),
                        "llm-extraction", null, null, null, null, null, Map.of(),
                        principalId));
                validRelationships.add(pr);
            }
        }
        List<String> edgeIds = store.addEdges(edgeInputs, tenantId);
        for (int k = 0; k < edgeIds.size(); k++) {
            ParsedRelationship pr = validRelationships.get(k);
            relationships.add(new ExtractedRelationship(
                    edgeIds.get(k), pr.source(), pr.target(), pr.type(), pr.origin()));
        }

        List<Contradiction> contradictions = new ArrayList<>();
        for (ParsedContradiction pc : parsed.contradictions()) {
            contradictions.add(new Contradiction(
                    pc.entity(), pc.property(), pc.existing(), pc.extracted(), pc.explanation()));
        }

        return new ExtractionResult(entities, relationships, contradictions, entityNames);
    }

    private static String agentIdOf(PrincipalId principalId) {
        if (principalId == null) {return null;}
        String value = principalId.value();
        return value.startsWith("agent:") ? value.substring("agent:".length()) : null;
    }

    private String resolveNodeId(MindMapStore store, String name, Map<String, String> nameToNodeId, String tenantId) {
        String id = nameToNodeId.get(name);
        if (id != null) {return id;}

        MindMapNode node = store.resolveNode(name, null, tenantId);
        if (node != null) {return node.id();}

        if (fuzzyResolver != null && name.length() >= 4) {
            Optional<MindMapNode> fuzzy = fuzzyResolver.resolve(store, name, 0.95, null, tenantId);
            if (fuzzy.isPresent()) {
                LOG.fine("Fuzzy-resolved '" + name + "' to '" + fuzzy.get().name() + "'");
                return fuzzy.get().id();
            }
        }

        LOG.warning("Unresolvable edge endpoint: name='" + name + "' tenantId='" + tenantId + "'");
        return null;
    }

    private String findOrCreateSubgraph(String type, String tenantId) {
        Map<String, String> tenantCache = subgraphCache.computeIfAbsent(tenantId, t -> {
            Map<String, String> warm = new ConcurrentHashMap<>();
            for (MindMapSubgraph sg : store.listSubgraphs(t)) {
                warm.putIfAbsent(sg.type(), sg.id());
            }
            return warm;
        });
        return tenantCache.computeIfAbsent(type, t ->
            store.createSubgraph(new SubgraphInput(t, t, null), tenantId));
    }

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) return SubgraphTypes.GENERAL;
        return type.strip().toLowerCase();
    }

    public MemoryExtractionResult parseMemories(String passageText, List<String> entityNames,
                                                String subjectName, String tenantId) {
        if (passageText == null || passageText.isBlank()) return null;
        if (agentProviderInstance.isUnsatisfied()) return null;

        var sb = new StringBuilder();
        sb.append("Subject: ").append(subjectName).append("\n\n");
        sb.append("Known entities (use these exact canonical names in memory text):\n");
        for (String name : entityNames) {
            sb.append("- ").append(name).append("\n");
        }
        sb.append("\nText passage:\n").append(passageText);

        String llmResponse = invokeLlm(MEMORY_PROMPT, sb.toString());
        if (llmResponse == null) return null;
        return MemoryExtractionJsonParser.parse(llmResponse);
    }

    private String invokeLlm(String systemPrompt, String userPrompt) {
        AgentProvider provider = agentProviderInstance.get();
        try {
            var events = provider.invoke(AgentSessionConfig.of(systemPrompt, userPrompt))
                .collect().asList()
                .await().atMost(Duration.ofMinutes(2));

            boolean hasError = events.stream()
                .filter(AgentEvent.InvocationComplete.class::isInstance)
                .map(AgentEvent.InvocationComplete.class::cast)
                .anyMatch(AgentEvent.InvocationComplete::isError);
            if (hasError) {
                LOG.warning("LLM invocation completed with error flag");
                return null;
            }

            String text = events.stream()
                .filter(AgentEvent.TextDelta.class::isInstance)
                .map(AgentEvent.TextDelta.class::cast)
                .map(AgentEvent.TextDelta::text)
                .collect(Collectors.joining());

            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            LOG.warning("LLM invocation failed: " + e.getMessage());
            return null;
        }
    }
}
