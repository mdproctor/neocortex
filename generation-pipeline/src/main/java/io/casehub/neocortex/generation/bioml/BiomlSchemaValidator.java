package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;

import java.util.Set;

public class BiomlSchemaValidator {

    public record Deviation(String blockType, String fieldName, String value, int lineNumber) {}

    public record Result(String cleanedText, List<Deviation> deviations) {}

    private static final Set<String> HEADER_KEYS = Set.of(
            "version", "subject", "subject-name", "sources", "layer");

    private static final Set<String> ENTITY_KEYS = Set.of(
            "type", "canonical", "aliases", "confidence", "source", "sources",
            "layer", "superseded-by", "replaces");

    private static final Set<String> PERIOD_KEYS = Set.of(
            "role", "description", "layer", "superseded-by", "replaces");

    private static final Set<String> EVENT_KEYS = Set.of(
            "when", "where", "source", "confidence", "relates", "expand",
            "grounds", "description", "layer", "superseded-by", "replaces");

    private static final Set<String> PARTICIPANT_KEYS = Set.of("role");

    private static final Set<String> PSYCH_KEYS = Set.of(
            "felt", "pattern", "mechanism", "behavioral", "contrast", "trigger");

    private static final Set<String> COMPUTED_KEYS = Set.of(
            "appraisal", "emotion", "caps-input", "evidence-weight");

    private static final Set<String> COGNITIVE_KEYS = Set.of(
            "content", "holder", "confidence", "evidence-weight", "source", "sources",
            "layer", "superseded-by", "replaces");

    private static final Set<String> THEME_KEYS = Set.of(
            "type", "description", "manifests-in", "relates", "evidence-weight",
            "layer", "superseded-by", "replaces");

    private static final Set<String> TENSION_KEYS = Set.of(
            "subject", "type", "description", "manifests-in", "relates", "evidence-weight",
            "layer", "superseded-by", "replaces");

    private static final Set<String> POLE_KEYS = Set.of("description", "pad");

    private static final Set<String> PERSONALITY_EXACT_KEYS = Set.of(
            "layer", "superseded-by", "replaces");

    private static final List<String> PERSONALITY_PREFIXES = List.of(
            "disposition-", "attachment-", "facet-");

    private static final Set<String> KNOWN_BLOCK_MARKERS = Set.of(
            "bioml", "entity", "period", "event", "participant",
            "belief", "goal", "fear", "reflection", "relationship",
            "theme", "wound", "tension", "drive", "muse",
            "personality");

    private static final Set<String> COGNITIVE_KINDS = Set.of(
            "belief", "goal", "fear", "reflection", "relationship");

    private static final Set<String> THEME_KINDS = Set.of(
            "theme", "wound", "drive", "muse");

    private static Set<String> keysForBlock(String blockType) {
        if (COGNITIVE_KINDS.contains(blockType)) return COGNITIVE_KEYS;
        if (THEME_KINDS.contains(blockType)) return THEME_KEYS;
        return switch (blockType) {
            case "bioml"                   -> HEADER_KEYS;
            case "entity"                  -> ENTITY_KEYS;
            case "period"                  -> PERIOD_KEYS;
            case "event"                   -> EVENT_KEYS;
            case "participant"             -> PARTICIPANT_KEYS;
            case "psych"                   -> PSYCH_KEYS;
            case "computed"                -> COMPUTED_KEYS;
            case "tension"                 -> TENSION_KEYS;
            case "approach", "avoidance"   -> POLE_KEYS;
            default                        -> null;
        };
    }

    public static Result validate(String input) {
        return validate(input, new FixScriptRegistry());
    }

    public static Result validate(String input, FixScriptRegistry fixScripts) {
        var deviations = new ArrayList<Deviation>();
        var output = new StringBuilder();
        var blockStack = new ArrayDeque<BlockContext>();
        boolean inMultiLineDescription = false;
        int multiLineBaseIndent = -1;
        var tensionState = new java.util.HashMap<Integer, TensionTracker>();

        String[] lines = input.split("\n", -1);
        int lastLine = lines.length - 1;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            int lineNumber = i + 1;

            if (raw.isBlank()) {
                if (i < lastLine) output.append(raw).append("\n");
                continue;
            }

            int indent = 0;
            while (indent < raw.length() && raw.charAt(indent) == ' ') indent++;
            String content = raw.substring(indent);

            while (!blockStack.isEmpty() && blockStack.peek().indent >= indent) {
                BlockContext popped = blockStack.pop();
                inMultiLineDescription = false;
                if (popped.type.equals("tension")) {
                    TensionTracker tracker = tensionState.remove(popped.indent);
                    if (tracker != null && tracker.hasPoles && !tracker.hasSubject) {
                        deviations.add(new Deviation("tension", "subject",
                                "required when approach/avoidance present", tracker.lineNumber));
                    }
                }
            }

            if (inMultiLineDescription && indent >= multiLineBaseIndent) {
                output.append(raw).append("\n");
                continue;
            }
            inMultiLineDescription = false;

            if (content.startsWith("@")) {
                String marker = content.split("\\s+", 2)[0].substring(1);
                if (KNOWN_BLOCK_MARKERS.contains(marker)) {
                    blockStack.push(new BlockContext(marker, indent));
                    if (marker.equals("tension")) {
                        tensionState.put(indent, new TensionTracker(lineNumber));
                    }
                }
                output.append(raw).append("\n");
                continue;
            }

            if (content.startsWith("> ")) {
                output.append(raw).append("\n");
                continue;
            }

            if (content.equals("psych")) {
                blockStack.push(new BlockContext("psych", indent));
                output.append(raw).append("\n");
                continue;
            }

            if (content.equals("computed")) {
                blockStack.push(new BlockContext("computed", indent));
                output.append(raw).append("\n");
                continue;
            }

            if (content.equals("approach") || content.equals("avoidance")) {
                blockStack.push(new BlockContext(content, indent));
                if (!blockStack.isEmpty()) {
                    for (var bc : blockStack) {
                        if (bc.type.equals("tension")) {
                            TensionTracker t = tensionState.get(bc.indent);
                            if (t != null) t.hasPoles = true;
                            break;
                        }
                    }
                }
                output.append(raw).append("\n");
                continue;
            }

            String currentBlockType = blockStack.isEmpty() ? null : blockStack.peek().type;

            if (currentBlockType == null) {
                output.append(raw).append("\n");
                continue;
            }

            int colonPos = content.indexOf(':');
            if (colonPos <= 0) {
                output.append(raw).append("\n");
                continue;
            }

            String key = content.substring(0, colonPos).trim();
            String value = content.substring(colonPos + 1).trim();

            if (currentBlockType.equals("event") && key.equals("description") && value.isEmpty()) {
                inMultiLineDescription = true;
                multiLineBaseIndent = indent + 2;
                output.append(raw).append("\n");
                continue;
            }

            var fixResult = fixScripts.tryApply(key, value);
            if (fixResult != null) {
                if (fixResult.action() == FixScript.Action.DROP) {
                    continue;
                }
                if (fixResult.action() == FixScript.Action.RENAME) {
                    key = fixResult.key();
                    value = fixResult.value();
                    String padding = " ".repeat(indent);
                    output.append(padding).append(key).append(": ").append(value).append("\n");
                    continue;
                }
            }

            if (isKnownKey(currentBlockType, key)) {
                output.append(raw).append("\n");
                if (currentBlockType.equals("tension") && key.equals("subject")) {
                    for (var bc : blockStack) {
                        if (bc.type.equals("tension")) {
                            TensionTracker t = tensionState.get(bc.indent);
                            if (t != null) t.hasSubject = true;
                            break;
                        }
                    }
                }
                if ((currentBlockType.equals("approach") || currentBlockType.equals("avoidance"))
                        && key.equals("pad")) {
                    validatePad(value, currentBlockType, lineNumber, deviations);
                }
            } else {
                deviations.add(new Deviation(currentBlockType, key, value, lineNumber));
            }
        }

        for (var tracker : tensionState.values()) {
            if (tracker.hasPoles && !tracker.hasSubject) {
                deviations.add(new Deviation("tension", "subject",
                        "required when approach/avoidance present", tracker.lineNumber));
            }
        }

        return new Result(output.toString(), deviations);
    }

    private static void validatePad(String value, String blockType, int lineNumber,
                                     List<Deviation> deviations) {
        String[] vals = value.split(",\\s*");
        if (vals.length != 3) {
            deviations.add(new Deviation(blockType, "pad",
                    "expected 3 values, got " + vals.length, lineNumber));
            return;
        }
        for (String v : vals) {
            try {
                double d = Double.parseDouble(v.trim());
                if (d < -1.0 || d > 1.0) {
                    deviations.add(new Deviation(blockType, "pad",
                            "value " + v.trim() + " outside [-1, 1]", lineNumber));
                    return;
                }
            } catch (NumberFormatException e) {
                deviations.add(new Deviation(blockType, "pad",
                        "non-numeric value: " + v.trim(), lineNumber));
                return;
            }
        }
    }

    private static boolean isKnownKey(String blockType, String key) {
        if (blockType.equals("personality")) {
            if (PERSONALITY_EXACT_KEYS.contains(key)) return true;
            for (String prefix : PERSONALITY_PREFIXES) {
                if (key.startsWith(prefix)) return true;
            }
            return false;
        }

        Set<String> knownKeys = keysForBlock(blockType);
        return knownKeys != null && knownKeys.contains(key);
    }

    private record BlockContext(String type, int indent) {}

    private static class TensionTracker {
        final int lineNumber;
        boolean hasSubject;
        boolean hasPoles;
        TensionTracker(int lineNumber) { this.lineNumber = lineNumber; }
    }
}
