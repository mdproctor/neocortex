package io.casehub.neocortex.generation.bioml;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public class BiomlCompiler {

    private static final MemoryDomain EXPERIENCE = new MemoryDomain("experience");
    private static final MemoryDomain REFLECTION = new MemoryDomain("reflection");
    private static final MemoryDomain RELATIONSHIP = new MemoryDomain("relationship");
    private static final MemoryDomain MOOD = new MemoryDomain("mood");

    public record CompileResult(
        int nodes, int edges, int memories,
        Map<String, String> entityNodeIds,
        BiomlBlock.Personality personality
    ) {}

    public static CompileResult compile(
            BiomlDocument doc,
            MindMapStore mindMap,
            CaseMemoryStore memory,
            String tenantId) {
        var ctx = new CompileContext(doc, mindMap, memory, tenantId);

        for (var entity : doc.entities()) {
            if (entity.meta().supersededBy() != null) {continue;}
            compileEntity(entity, ctx);
        }

        for (var period : doc.periods()) {
            if (period.meta().supersededBy() != null) {continue;}
            compilePeriod(period, ctx);
        }

        for (var cognitive : doc.cognitiveEntries()) {
            if (cognitive.meta().supersededBy() != null) {continue;}
            compileCognitive(cognitive, ctx);
        }

        for (var theme : doc.themes()) {
            if (theme.meta().supersededBy() != null) {continue;}
            compileTheme(theme, ctx);
        }

        return new CompileResult(ctx.nodeCount, ctx.edgeCount, ctx.memoryCount,
                                 Map.copyOf(ctx.entityNodeIds), doc.personality());
    }

    private static void compileEntity(BiomlBlock.Entity entity, CompileContext ctx) {
        String nodeId;
        var    existing = ctx.mindMap.resolveNode(entity.canonical(), null, ctx.tenantId);
        if (existing != null) {
            nodeId = existing.id();
        } else {
            String subgraphType = mapEntityTypeToSubgraph(entity.type());
            String subgraphId   = ctx.getOrCreateSubgraph(subgraphType, entity.type());

            var nodeInput = NodeInput.of(entity.canonical(), subgraphId)
                                     .withConfidence(mapConfidence(entity.confidence()));

            if (!entity.aliases().isEmpty()) {
                nodeInput = nodeInput.withProperty("aliases", String.join(", ", entity.aliases()));
            }

            nodeId = ctx.mindMap.addNode(nodeInput, ctx.tenantId);
            ctx.nodeCount++;
        }

        ctx.entityNodeIds.put(entity.id(), nodeId);
        ctx.canonicalNames.put(entity.id(), entity.canonical());

        for (String alias : entity.aliases()) {
            ctx.mindMap.addAlias(nodeId, alias, ctx.tenantId);
        }

        for (var psych : entity.psychBlocks()) {
            storePsychMemories(psych, entity.id(), entity.id(), ctx);
        }

        for (var period : entity.periods()) {
            if (period.meta().supersededBy() != null) {continue;}
            compilePeriodRelationships(period, nodeId, ctx);
            compilePeriodPsych(period, nodeId, ctx);
            compilePeriodMemories(period, entity.id(), ctx);
            compileEntityPeriodEvents(period, ctx);
        }

        for (var rel : entity.relationships()) {
            compileRelationship(rel, nodeId, ctx);
        }
    }

    private static void compilePeriod(BiomlBlock.Period period, CompileContext ctx) {
        String subjectId = ctx.doc.header().subject();
        if (period.description() != null && !period.description().isBlank()) {
            var subject = Subject.of("entity", subjectId);
            var input = MemoryInput.of(subject, EXPERIENCE, ctx.tenantId, period.description())
                    .withAttribute("period-id", period.id())
                    .withAttribute("date-range", period.dateRange() != null ? period.dateRange() : "");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        for (var psych : period.psychBlocks()) {
            storePsychMemories(psych, subjectId, period.id(), ctx);
        }
        for (var event : period.events()) {
            if (event.meta().supersededBy() != null) {continue;}
            compileEvent(event, ctx);
        }
        for (var subPeriod : period.subPeriods()) {
            if (subPeriod.meta().supersededBy() != null) {continue;}
            compilePeriod(subPeriod, ctx);
        }
    }

    private static void compileEntityPeriodEvents(BiomlBlock.Period period, CompileContext ctx) {
        for (var event : period.events()) {
            if (event.meta().supersededBy() != null) {continue;}
            compileEvent(event, ctx);
        }
        for (var subPeriod : period.subPeriods()) {
            if (subPeriod.meta().supersededBy() != null) {continue;}
            compileEntityPeriodEvents(subPeriod, ctx);
        }
    }

    private static void compilePeriodRelationships(BiomlBlock.Period period,
            String sourceNodeId, CompileContext ctx) {
        for (var rel : period.relationships()) {
            compileRelationship(rel, sourceNodeId, ctx);
        }
        for (var subPeriod : period.subPeriods()) {
            compilePeriodRelationships(subPeriod, sourceNodeId, ctx);
        }
    }

    private static void compilePeriodMemories(BiomlBlock.Period period,
            String entityRef, CompileContext ctx) {
        if (period.description() != null && !period.description().isBlank()) {
            String text = period.description();
            String entityName = ctx.resolveCanonicalName(entityRef);
            if (entityName != null) {
                text = entityName + ": " + text;
            }
            var subject = Subject.of("entity", entityRef);
            var input = MemoryInput.of(subject, EXPERIENCE, ctx.tenantId, text)
                    .withAttribute("period-id", period.id())
                    .withAttribute("date-range", period.dateRange() != null ? period.dateRange() : "");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        for (var psych : period.psychBlocks()) {
            storePsychMemories(psych, entityRef, period.id(), ctx);
        }
        for (var subPeriod : period.subPeriods()) {
            if (subPeriod.meta().supersededBy() != null) {continue;}
            compilePeriodMemories(subPeriod, entityRef, ctx);
        }
    }

    private static void compilePeriodPsych(BiomlBlock.Period period,
            String nodeId, CompileContext ctx) {
        for (var psych : period.psychBlocks()) {
            if (psych.computed() != null) {
                applyComputedToNode(psych.computed(), nodeId, ctx);
            }
        }
    }

    private static void compileEvent(BiomlBlock.Event event, CompileContext ctx) {
        String subjectId = ctx.doc.header().subject();

        for (var participant : event.participants()) {
            var sb = new StringBuilder();

            String participantName = ctx.resolveCanonicalName(participant.entityRef());
            if (participantName != null) {
                sb.append(participantName).append(": ");
            }

            sb.append(event.description());

            for (var psych : participant.psychBlocks()) {
                if (!psych.felt().isEmpty()) {
                    sb.append(" Felt: ").append(String.join(", ", psych.felt())).append(".");
                }
                if (!psych.mechanisms().isEmpty()) {
                    sb.append(" Mechanism: ").append(String.join(", ", psych.mechanisms())).append(".");
                }
            }

            appendRelates(event.relates(), sb, ctx);

            var subject = Subject.of("entity", participant.entityRef());
            var input = MemoryInput.of(subject, EXPERIENCE, ctx.tenantId, sb.toString())
                                   .withConfidence(mapConfidence(event.confidence()))
                                   .withAttribute("event-id", event.id())
                                   .withAttribute("when", event.when())
                                   .withAttribute("role", participant.role());

            if (event.where() != null && !event.where().isEmpty()) {
                input = input.withAttribute("where", event.where());
            }
            if (event.source() != null && !event.source().isEmpty()) {
                input = input.withAttribute("source", event.source());
            }

            var computed = participant.psychBlocks().stream()
                                      .map(BiomlBlock.Psych::computed)
                                      .filter(c -> c != null)
                                      .findFirst()
                                      .orElse(null);

            if (computed != null && !computed.appraisal().isEmpty()) {
                Double p = computed.appraisal().get("conduciveness");
                Double a = computed.appraisal().get("control");
                Double d = computed.appraisal().get("norm-compat");
                input = input.withPad(p, a, d);
            }

            ctx.memory.store(input);
            ctx.memoryCount++;

            for (var psych : participant.psychBlocks()) {
                storePsychMemories(psych, participant.entityRef(), event.id(), ctx);
            }
        }

        if (event.participants().isEmpty()) {
            var sb = new StringBuilder(event.description());
            appendRelates(event.relates(), sb, ctx);

            var subject = Subject.of("entity", subjectId);
            var input = MemoryInput.of(subject, EXPERIENCE, ctx.tenantId, sb.toString())
                                   .withConfidence(mapConfidence(event.confidence()))
                                   .withAttribute("event-id", event.id())
                                   .withAttribute("when", event.when());
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
    }

    private static void appendRelates(java.util.List<String> relates, StringBuilder sb, CompileContext ctx) {
        if (relates == null || relates.isEmpty()) {return;}
        var names = new java.util.ArrayList<String>();
        for (String ref : relates) {
            String name = ctx.resolveCanonicalName(ref);
            if (name != null) {
                names.add(name);
            }
        }
        if (!names.isEmpty()) {
            sb.append(" Related to: ").append(String.join(", ", names)).append(".");
        }
    }


    private static void compileRelationship(BiomlBlock.Relationship rel,
                                            String sourceNodeId, CompileContext ctx) {
        String targetNodeId = resolveEntityNode(rel.target(), ctx);
        if (targetNodeId == null) {return;}
        var edgeInput = EdgeInput.of(sourceNodeId, targetNodeId, rel.type());
        ctx.mindMap.addEdge(edgeInput, ctx.tenantId);
        ctx.edgeCount++;
    }

    private static void compileCognitive(BiomlBlock.Cognitive cognitive, CompileContext ctx) {
        String subgraphId = ctx.getOrCreateSubgraph(SubgraphTypes.COGNITIVE, "cognitive");
        var nodeInput = NodeInput.of(cognitive.id(), subgraphId)
                                 .withConfidence(mapConfidence(cognitive.confidence()))
                                 .withProperty("kind", cognitive.kind())
                                 .withProperty("content", cognitive.content());

        String nodeId = ctx.mindMap.addNode(nodeInput, ctx.tenantId);
        ctx.nodeCount++;

        if (cognitive.holder() != null && !cognitive.holder().isEmpty()) {
            String holderNodeId = resolveEntityNode(cognitive.holder(), ctx);
            if (holderNodeId != null) {
                var edge = EdgeInput.of(holderNodeId, nodeId, "holds-" + cognitive.kind());
                ctx.mindMap.addEdge(edge, ctx.tenantId);
                ctx.edgeCount++;
            }
        }

        if (cognitive.content() != null && !cognitive.content().isBlank()) {
            String holderId = cognitive.holder() != null ? cognitive.holder() : ctx.doc.header().subject();
            var subject = Subject.of("entity", holderId);
            var domain = "relationship".equals(cognitive.kind()) ? RELATIONSHIP : REFLECTION;
            var input = MemoryInput.of(subject, domain, ctx.tenantId, cognitive.content())
                    .withConfidence(mapConfidence(cognitive.confidence()))
                    .withAttribute("kind", cognitive.kind())
                    .withAttribute("cognitive-id", cognitive.id());
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
    }

    private static void compileTheme(BiomlBlock.Theme theme, CompileContext ctx) {
        if (theme.description() != null && !theme.description().isBlank()) {
            String holderId = ctx.doc.header().subject();
            var subject = Subject.of("entity", holderId);
            var input = MemoryInput.of(subject, REFLECTION, ctx.tenantId, theme.description())
                    .withAttribute("kind", theme.kind())
                    .withAttribute("theme-id", theme.id());
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        for (var psych : theme.psychBlocks()) {
            storePsychMemories(psych, ctx.doc.header().subject(), theme.id(), ctx);
        }
    }

    private static String resolveEntityNode(String entityRef, CompileContext ctx) {
        String existing = ctx.entityNodeIds.get(entityRef);
        if (existing != null) {return existing;}

        var resolved = ctx.mindMap.resolveNode(entityRef, null, ctx.tenantId);
        if (resolved != null) {
            ctx.entityNodeIds.put(entityRef, resolved.id());
            return resolved.id();
        }

        java.util.logging.Logger.getLogger("BiomlCompiler").warning(
                "Unresolved entity reference '" + entityRef + "' — skipping");
        return null;
    }

    private static void storePsychMemories(BiomlBlock.Psych psych,
            String entityRef, String contextId, CompileContext ctx) {
        var subject = Subject.of("entity", entityRef);
        if (!psych.felt().isEmpty()) {
            var input = MemoryInput.of(subject, MOOD, ctx.tenantId,
                    String.join("; ", psych.felt()))
                    .withAttribute("context-id", contextId);
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        if (!psych.patterns().isEmpty()) {
            var input = MemoryInput.of(subject, REFLECTION, ctx.tenantId,
                    String.join("; ", psych.patterns()))
                    .withAttribute("context-id", contextId)
                    .withAttribute("kind", "pattern");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        if (!psych.mechanisms().isEmpty()) {
            var input = MemoryInput.of(subject, REFLECTION, ctx.tenantId,
                    String.join("; ", psych.mechanisms()))
                    .withAttribute("context-id", contextId)
                    .withAttribute("kind", "mechanism");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        if (!psych.behavioral().isEmpty()) {
            var input = MemoryInput.of(subject, EXPERIENCE, ctx.tenantId,
                    String.join("; ", psych.behavioral()))
                    .withAttribute("context-id", contextId)
                    .withAttribute("kind", "behavioral");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
        if (!psych.triggers().isEmpty()) {
            var input = MemoryInput.of(subject, REFLECTION, ctx.tenantId,
                    String.join("; ", psych.triggers()))
                    .withAttribute("context-id", contextId)
                    .withAttribute("kind", "trigger");
            ctx.memory.store(input);
            ctx.memoryCount++;
        }
    }

    private static void applyComputedToNode(BiomlBlock.Computed computed,
            String nodeId, CompileContext ctx) {
        Double p = computed.appraisal().get("conduciveness");
        Double a = computed.appraisal().get("control");
        Double d = computed.appraisal().get("norm-compat");
        if (p != null || a != null || d != null) {
            ctx.mindMap.updateNode(nodeId,
                    NodeUpdate.empty().withPad(p, a, d), ctx.tenantId);
        }
    }

    private static Confidence mapConfidence(String confidenceStr) {
        if (confidenceStr == null || confidenceStr.isEmpty()) {
            return Confidence.unknown(0.5);
        }
        var now = Instant.now();
        return switch (confidenceStr) {
            case "stated" -> Confidence.stated(1.0, now);
            case "inferred" -> Confidence.inferred(0.7, now);
            case "speculated" -> Confidence.speculated(0.4, now);
            default -> Confidence.unknown(0.5);
        };
    }

    private static String mapEntityTypeToSubgraph(String entityType) {
        if (entityType == null || entityType.isEmpty()) return SubgraphTypes.GENERAL;
        return switch (entityType) {
            case "person" -> SubgraphTypes.PERSON;
            case "place" -> SubgraphTypes.PLACE;
            case "organisation" -> SubgraphTypes.ORGANISATION;
            case "concept" -> SubgraphTypes.CONCEPT;
            case "activity" -> SubgraphTypes.ACTIVITY;
            default -> SubgraphTypes.GENERAL;
        };
    }

    private static class CompileContext {
        final BiomlDocument doc;
        final MindMapStore mindMap;
        final CaseMemoryStore memory;
        final String tenantId;
        final Map<String, String> entityNodeIds = new LinkedHashMap<>();
        final Map<String, String> subgraphIds = new LinkedHashMap<>();
        int nodeCount;
        int edgeCount;
        int memoryCount;
        final Map<String, String> canonicalNames = new LinkedHashMap<>();


        CompileContext(BiomlDocument doc, MindMapStore mindMap,
                CaseMemoryStore memory, String tenantId) {
            this.doc = doc;
            this.mindMap = mindMap;
            this.memory = memory;
            this.tenantId = tenantId;
        }

        String getOrCreateSubgraph(String type, String name) {
            return subgraphIds.computeIfAbsent(type, t -> {
                var input = new SubgraphInput(name, t, null);
                return mindMap.createSubgraph(input, tenantId);
            });
        }

        String resolveCanonicalName(String entityRef) {
            String cached = canonicalNames.get(entityRef);
            if (cached != null) {return cached;}
            String nodeId = entityNodeIds.get(entityRef);
            if (nodeId == null) {return null;}
            var node = mindMap.getNode(nodeId, tenantId);
            if (node == null) {return null;}
            canonicalNames.put(entityRef, node.name());
            return node.name();
        }

    }
}
