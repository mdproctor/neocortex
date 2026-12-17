package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.List;

public class FixScriptRegistry {

    private final List<FixScript> scripts = new ArrayList<>();

    public void register(FixScript script) {
        scripts.add(script);
    }

    public FixScript.Result tryApply(String key, String value) {
        for (var script : scripts) {
            if (script.matches(key)) {
                return script.apply(key, value);
            }
        }
        return null;
    }
}
