package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;

import java.util.ArrayList;
import java.util.List;

final class MemoryScanner {

    private MemoryScanner() {}

    static List<Memory> scanAll(CaseMemoryStore memory, String tenantId, String domain) {
        var all = new ArrayList<Memory>();
        String cursor = null;
        while (true) {
            var page = memory.scan(new MemoryScanRequest(tenantId, domain, null, null, 500, cursor));
            all.addAll(page);
            if (page.size() < 500) break;
            cursor = page.getLast().memoryId();
        }
        return all;
    }

    static double parseDouble(String value, double fallback) {
        if (value == null) return fallback;
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
