package io.casehub.neocortex.generation;

import io.casehub.neocortex.entity.token.SurfaceFormTrie;
import io.casehub.neocortex.entity.token.TrieMatch;
import io.casehub.neocortex.mindmap.AnnotatedPassage;
import io.casehub.neocortex.mindmap.CandidateEntity;
import io.casehub.neocortex.mindmap.JaroWinkler;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.ResolvedEntity;

import java.util.ArrayList;
import java.util.Map;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class PassageEntityAnnotator {

    private static final double JW_THRESHOLD = 0.80;
    private static final int CO_OCCURRENCE_WINDOW = 5;
    private static final Pattern PROPER_NOUN = Pattern.compile(
            "\\b[A-Z][a-z]+(?:\\s+[A-Z][a-z]+)*\\b");

    private PassageEntityAnnotator() {}

    public static AnnotatedPassage annotate(
            Passage passage,
            SurfaceFormTrie trie,
            MindMapStore store,
            String tenantId,
            Deque<Set<String>> recentEntityIds) {
        String          text    = passage.text();
        List<TrieMatch> matches = trie.scan(text);

        List<ResolvedEntity> resolved = matches.stream()
                                               .map(m -> new ResolvedEntity(
                                                       m.form().entityId(),
                                                       m.form().text(),
                                                       text.substring(m.startOffset(), m.endOffset()),
                                                       m.startOffset(),
                                                       m.endOffset()))
                                               .toList();

        List<int[]> coveredSpans = matches.stream()
                                          .map(m -> new int[]{m.startOffset(), m.endOffset()})
                                          .toList();

        List<MindMapNode> allNodes = store.search(MindMapQuery.of(tenantId, 500));

        List<CandidateEntity> candidates = new ArrayList<>();
        Matcher               matcher    = PROPER_NOUN.matcher(text);
        while (matcher.find()) {
            if (spanCovered(matcher.start(), matcher.end(), coveredSpans)) {
                continue;
            }
            String noun = matcher.group();
            for (MindMapNode node : allNodes) {
                double sim = JaroWinkler.similarity(noun, node.name());
                if (sim >= JW_THRESHOLD) {
                    candidates.add(new CandidateEntity(
                            node.id(), node.name(), noun, sim));
                }
            }
        }

        Set<String> thisPassageEntities = resolved.stream()
                                                  .map(ResolvedEntity::entityId)
                                                  .collect(Collectors.toSet());

        Map<String, String> idToName = allNodes.stream()
                                               .collect(Collectors.toMap(MindMapNode::id, MindMapNode::name, (a, b) -> a));
        List<String> coOccurrence = recentEntityIds.stream()
                                                   .flatMap(Set::stream)
                                                   .distinct()
                                                   .map(id -> idToName.getOrDefault(id, id))
                                                   .toList();

        recentEntityIds.addLast(thisPassageEntities);
        if (recentEntityIds.size() > CO_OCCURRENCE_WINDOW) {
            recentEntityIds.removeFirst();
        }

        return new AnnotatedPassage(
                text, resolved, candidates, coOccurrence,
                passage.source(), passage.category(), passage.dateHint());
    }

    private static boolean spanCovered(int start, int end,
                                       List<int[]> coveredSpans) {
        for (int[] span : coveredSpans) {
            if (start >= span[0] && end <= span[1]) return true;
        }
        return false;
    }
}
