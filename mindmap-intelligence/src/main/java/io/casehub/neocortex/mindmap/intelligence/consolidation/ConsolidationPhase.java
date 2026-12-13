package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.journal.CognitiveJournal;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.platform.agent.session.SessionPipeline;

import java.util.List;

public interface ConsolidationPhase {
    String name();
    void run(String tenantId, List<String> subgraphPriority);

    default void beginTick() {}

    default void setSessionPipeline(SessionPipeline pipeline) {}

    default void setCognitiveJournal(CognitiveJournal journal) {}

    /**
     * Gives the phase the clock it reads time from. {@link ConsolidationScheduler#setClock}
     * passes its clock to every phase; phases that read no time ignore it.
     */
    default void setClock(java.time.Clock clock) {}

    default void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {}


    default List<AttentionSignal> signals() {return List.of();}

    default List<ConsolidationArtifact> artifacts() {return List.of();}

    default int inputNodeCount()  { return 0; }
    default int outputNodeCount() { return artifacts().size(); }

    default ConsolidationCapability capability()    {return ConsolidationCapability.empty();}

    default PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return PhaseOutcome.ZERO;
    }
}
