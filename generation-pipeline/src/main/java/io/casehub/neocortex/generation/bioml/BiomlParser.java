package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class BiomlParser {

    public static BiomlDocument parse(String input) {
        var ctx = new ParseContext(tokenise(input));
        return parseDocument(ctx);
    }

    public record ValidationResult(boolean valid, List<UnclosedBlock> unclosedBlocks, Integer truncatedAtLine) {
        static final ValidationResult VALID = new ValidationResult(true, List.of(), null);
    }

    public record UnclosedBlock(String type, String name, int lineNumber) {}

    public static ValidationResult validate(String input) {
        if (input == null || input.isBlank()) {return ValidationResult.VALID;}
        if (input.endsWith("\n")) {return ValidationResult.VALID;}

        var lines = tokenise(input);
        if (lines.isEmpty()) {return ValidationResult.VALID;}

        var stack   = new ArrayList<UnclosedBlock>();
        var indents = new ArrayList<Integer>();

        for (var line : lines) {
            while (!indents.isEmpty() && indents.getLast() >= line.indent) {
                indents.removeLast();
                stack.removeLast();
            }
            if (line.content.startsWith("@") && !line.content.startsWith("@bioml")) {
                String[] parts = line.content.split("\\s+", 2);
                String   type  = parts[0].substring(1);
                String   name  = parts.length > 1 ? parts[1].split("\\s+")[0].split("\\(")[0].trim() : "";
                stack.add(new UnclosedBlock(type, name, line.lineNumber));
                indents.add(line.indent);
            }
        }

        var unclosed = new ArrayList<UnclosedBlock>();
        for (int i = 0; i < stack.size(); i++) {
            if (indents.get(i) > 0) {
                unclosed.add(stack.get(i));
            }
        }

        if (unclosed.isEmpty()) {return ValidationResult.VALID;}
        return new ValidationResult(false, unclosed, unclosed.getFirst().lineNumber());
    }


    record Line(int indent, String content, int lineNumber) {}

    static class ParseContext {
        final List<Line> lines;
        int pos;

        ParseContext(List<Line> lines) {
            this.lines = lines;
            this.pos = 0;
        }

        boolean hasMore() {
            return pos < lines.size();
        }

        Line peek() {
            return lines.get(pos);
        }

        Line next() {
            return lines.get(pos++);
        }

        boolean peekHasIndentGreaterThan(int indent) {
            return hasMore() && peek().indent > indent;
        }
    }

    static List<Line> tokenise(String input) {
        var lines = new ArrayList<Line>();
        var rawLines = input.split("\n", -1);
        for (int i = 0; i < rawLines.length; i++) {
            String raw = rawLines[i];
            if (raw.isBlank()) continue;
            int indent = 0;
            while (indent < raw.length() && raw.charAt(indent) == ' ') indent++;
            lines.add(new Line(indent, raw.substring(indent), i + 1));
        }
        return lines;
    }

    private static BiomlDocument parseDocument(ParseContext ctx) {
        BiomlDocument.Header   header           = null;
        var                    entities         = new ArrayList<BiomlBlock.Entity>();
        var                    periods          = new ArrayList<BiomlBlock.Period>();
        var                    cognitiveEntries = new ArrayList<BiomlBlock.Cognitive>();
        var                    themes              = new ArrayList<BiomlBlock.Theme>();
        var                    ambivalentTensions  = new ArrayList<BiomlBlock.AmbivalentTension>();
        BiomlBlock.Personality personality          = null;
        var                    seenBlockIds     = new HashMap<String, Set<String>>();

        while (ctx.hasMore()) {
            Line line = ctx.peek();
            if (line.content.startsWith("@bioml")) {
                ctx.next();
                header = parseHeader(ctx, line.indent);
            } else if (line.content.startsWith("@entity ")) {
                String id = extractBlockId(line.content, "@entity ");
                checkDuplicateBlockId(seenBlockIds, "entity", id, line.lineNumber);
                ctx.next();
                entities.add(parseEntity(ctx, line));
            } else if (line.content.startsWith("@period ")) {
                String idAndDate   = line.content.substring("@period ".length()).trim();
                var    dateMatcher = Pattern.compile("(.+?)\\s+\\((.+?)\\)").matcher(idAndDate);
                String id          = dateMatcher.matches() ? dateMatcher.group(1).trim() : idAndDate;
                checkDuplicateBlockId(seenBlockIds, "period", id, line.lineNumber);
                ctx.next();
                periods.add(parsePeriod(ctx, line));
            } else if (line.content.startsWith("@belief ") || line.content.startsWith("@goal ") || line.content.startsWith("@fear ") || line.content.startsWith("@reflection ") || line.content.startsWith("@relationship ")) {
                String[] parts = line.content.split("\\s+", 2);
                String   type  = parts[0].substring(1);
                String   id    = parts.length > 1 ? parts[1] : "";
                if (!"relationship".equals(type)) {
                    checkDuplicateBlockId(seenBlockIds, type, id, line.lineNumber);
                }
                ctx.next();
                cognitiveEntries.add(parseCognitive(ctx, line));
            } else if (line.content.startsWith("@tension ") && hasAmbivalenceSubBlocks(ctx, line.indent)) {
                String[] parts = line.content.split("\\s+", 2);
                String   id    = parts.length > 1 ? parts[1] : "";
                checkDuplicateBlockId(seenBlockIds, "tension", id, line.lineNumber);
                ctx.next();
                ambivalentTensions.add(parseAmbivalentTension(ctx, line));
            } else if (line.content.startsWith("@theme ") || line.content.startsWith("@wound ") || line.content.startsWith("@tension ") || line.content.startsWith("@drive ") || line.content.startsWith("@muse ")) {
                String[] parts = line.content.split("\\s+", 2);
                String   kind  = parts[0].substring(1);
                String   id    = parts.length > 1 ? parts[1] : "";
                checkDuplicateBlockId(seenBlockIds, kind, id, line.lineNumber);
                ctx.next();
                themes.add(parseTheme(ctx, line));
            } else if (line.content.startsWith("@personality ")) {
                ctx.next();
                personality = parsePersonality(ctx, line);
            } else if (line.content.startsWith("@")) {
                String marker = line.content.split("\\s+", 2)[0];
                java.util.logging.Logger.getLogger("BiomlParser").warning("Unknown BioML marker '" + marker + "' at line " + line.lineNumber + ", skipping");
                ctx.next();
                skipBlock(ctx, line.indent);
            } else {
                ctx.next();
            }
        }

        if (header == null) {
            throw new BiomlParseException("Missing @bioml header");
        }
        return new BiomlDocument(header, entities, periods, cognitiveEntries, themes, ambivalentTensions, personality);
    }

    private static void checkDuplicateBlockId(Map<String, Set<String>> seenBlockIds, String type, String name, int lineNumber) {
        seenBlockIds.computeIfAbsent(type, k -> new HashSet<>());
        if (!seenBlockIds.get(type).add(name)) {
            throw new BiomlParseException("Duplicate block-id " + type + ":" + name + " at line " + lineNumber);
        }
    }


    private static BiomlDocument.Header parseHeader(ParseContext ctx, int parentIndent) {
        int          version     = 1;
        String       subject     = "";
        String       subjectName = "";
        List<String> sources     = List.of();
        Integer      layer       = null;

        while (ctx.hasMore() && ctx.peek().indent > parentIndent) {
            Line   line  = ctx.next();
            String key   = keyOf(line.content);
            String value = valueOf(line.content);
            switch (key) {
                case "version" -> {
                    try {version = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                }
                case "subject" -> subject = value;
                case "subject-name" -> subjectName = unquote(value);
                case "sources" -> sources = parseCommaSeparated(value);
                case "layer" -> {
                    try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                }
            }
        }
        return new BiomlDocument.Header(version, subject, subjectName, sources, layer);
    }

    private static BiomlBlock.Entity parseEntity(ParseContext ctx, Line blockLine) {
        String       id            = extractBlockId(blockLine.content, "@entity ");
        String       type          = "";
        String       canonical     = "";
        List<String> aliases       = List.of();
        String       confidence    = "";
        List<String> sources       = List.of();
        var          periods       = new ArrayList<BiomlBlock.Period>();
        var          relationships = new ArrayList<BiomlBlock.Relationship>();
        var          psychBlocks   = new ArrayList<BiomlBlock.Psych>();
        Integer      layer         = null;
        String       supersededBy  = null;
        List<String> replaces      = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.startsWith("@period ")) {
                ctx.next();
                periods.add(parsePeriod(ctx, line));
            } else if (line.content.startsWith("> ")) {
                ctx.next();
                relationships.add(parseRelationship(line.content));
            } else if (line.content.equals("psych")) {
                ctx.next();
                psychBlocks.add(parsePsych(ctx, line.indent));
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "type" -> type = value;
                    case "canonical" -> canonical = unquote(value);
                    case "aliases" -> aliases = parseListValue(value);
                    case "confidence" -> confidence = value;
                    case "source" -> sources = parseCommaSeparated(value);
                    case "sources" -> sources = parseCommaSeparated(value);
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Entity(id, type, canonical, aliases, confidence, sources,
                                     periods, relationships, psychBlocks,
                                     new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.Period parsePeriod(ParseContext ctx, Line blockLine) {
        String idAndDate   = blockLine.content.substring("@period ".length()).trim();
        String id;
        String dateRange   = "";
        var    dateMatcher = Pattern.compile("(.+?)\\s+\\((.+?)\\)").matcher(idAndDate);
        if (dateMatcher.matches()) {
            id        = dateMatcher.group(1).trim();
            dateRange = dateMatcher.group(2).trim();
        } else {
            id = idAndDate;
        }

        String       role          = null;
        String       description   = "";
        var          subPeriods    = new ArrayList<BiomlBlock.Period>();
        var          events        = new ArrayList<BiomlBlock.Event>();
        var          relationships = new ArrayList<BiomlBlock.Relationship>();
        var          psychBlocks   = new ArrayList<BiomlBlock.Psych>();
        Integer      layer         = null;
        String       supersededBy  = null;
        List<String> replaces      = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.startsWith("@period ")) {
                ctx.next();
                subPeriods.add(parsePeriod(ctx, line));
            } else if (line.content.startsWith("@event ")) {
                ctx.next();
                events.add(parseEvent(ctx, line));
            } else if (line.content.startsWith("> ")) {
                ctx.next();
                relationships.add(parseRelationship(line.content));
            } else if (line.content.equals("psych")) {
                ctx.next();
                psychBlocks.add(parsePsych(ctx, line.indent));
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "role" -> role = value;
                    case "description" -> description = parseMultiLine(ctx, line, value);
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Period(id, dateRange, role, description, subPeriods, events,
                                     relationships, psychBlocks,
                                     new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.Event parseEvent(ParseContext ctx, Line blockLine) {
        String       id           = extractBlockId(blockLine.content, "@event ");
        String       when         = "";
        String       where        = "";
        String       source       = "";
        String       confidence   = "";
        String       description  = "";
        List<String> relates      = List.of();
        var          participants = new ArrayList<BiomlBlock.Participant>();
        List<String> grounds      = List.of();
        String       expand       = null;
        Integer      layer        = null;
        String       supersededBy = null;
        List<String> replaces     = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.startsWith("@participant ")) {
                ctx.next();
                participants.add(parseParticipant(ctx, line));
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "when" -> when = value;
                    case "where" -> where = value;
                    case "source" -> source = value;
                    case "confidence" -> confidence = value;
                    case "relates" -> relates = parseCommaSeparated(value);
                    case "expand" -> expand = value;
                    case "grounds" -> grounds = parseCommaSeparated(value);
                    case "description" -> description = parseMultiLine(ctx, line, value);
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Event(id, when, where, source, confidence, description,
                                    relates, participants, grounds, expand,
                                    new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.Participant parseParticipant(ParseContext ctx, Line blockLine) {
        String entityRef = extractBlockId(blockLine.content, "@participant ");
        String role = "";
        var psychBlocks = new ArrayList<BiomlBlock.Psych>();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.equals("psych")) {
                ctx.next();
                psychBlocks.add(parsePsych(ctx, line.indent));
            } else {
                ctx.next();
                String key = keyOf(line.content);
                String value = valueOf(line.content);
                if (key.equals("role")) {
                    role = value;
                }
            }
        }
        return new BiomlBlock.Participant(entityRef, role, psychBlocks);
    }

    private static BiomlBlock.Psych parsePsych(ParseContext ctx, int parentIndent) {
        List<String> felt = List.of();
        List<String> patterns = List.of();
        List<String> mechanisms = List.of();
        List<String> behavioral = List.of();
        List<String> contrasts = List.of();
        List<String> triggers = List.of();
        BiomlBlock.Computed computed = null;

        while (ctx.hasMore() && ctx.peek().indent > parentIndent) {
            Line line = ctx.peek();
            if (line.content.equals("computed")) {
                ctx.next();
                computed = parseComputed(ctx, line.indent);
            } else {
                ctx.next();
                String key = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "felt" -> felt = parseCommaSeparated(value);
                    case "pattern" -> patterns = parseCommaSeparated(value);
                    case "mechanism" -> mechanisms = parseCommaSeparated(value);
                    case "behavioral" -> behavioral = parseCommaSeparated(value);
                    case "contrast" -> contrasts = parseCommaSeparated(value);
                    case "trigger" -> triggers = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Psych(felt, patterns, mechanisms, behavioral, contrasts,
                triggers, computed);
    }

    private static BiomlBlock.Computed parseComputed(ParseContext ctx, int parentIndent) {
        Map<String, Double> appraisal = Map.of();
        Map<String, Double> emotions = Map.of();
        List<String> capsInputs = List.of();
        String evidenceWeight = "";

        while (ctx.hasMore() && ctx.peek().indent > parentIndent) {
            Line line = ctx.next();
            String key = computedKeyOf(line.content);
            String value = computedValueOf(line.content, key);
            switch (key) {
                case "appraisal" -> appraisal = parseKeyValuePairs(value);
                case "emotion" -> emotions = parseEmotionPairs(value);
                case "caps-input" -> capsInputs = parseCommaSeparated(value);
                case "evidence-weight" -> evidenceWeight = value;
            }
        }
        return new BiomlBlock.Computed(appraisal, emotions, capsInputs, evidenceWeight);
    }

    private static BiomlBlock.Cognitive parseCognitive(ParseContext ctx, Line blockLine) {
        String[]     parts          = blockLine.content.split("\\s+", 2);
        String       kind           = parts[0].substring(1);
        String       id             = parts.length > 1 ? parts[1] : "";
        String       content        = "";
        String       holder         = "";
        String       confidence     = "";
        String       evidenceWeight = "";
        List<String> sources        = List.of();
        var          periods        = new ArrayList<BiomlBlock.Period>();
        Integer      layer          = null;
        String       supersededBy   = null;
        List<String> replaces       = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.startsWith("@period ")) {
                ctx.next();
                periods.add(parsePeriod(ctx, line));
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "content" -> content = unquote(value);
                    case "holder" -> holder = value;
                    case "confidence" -> confidence = value;
                    case "evidence-weight" -> evidenceWeight = value;
                    case "source", "sources" -> sources = parseCommaSeparated(value);
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Cognitive(kind, id, content, holder, confidence,
                                        evidenceWeight, sources, periods,
                                        new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.Personality parsePersonality(ParseContext ctx, Line blockLine) {
        String               entityRef    = extractBlockId(blockLine.content, "@personality ");
        Map<String, String>  disposition  = new LinkedHashMap<>();
        Map<String, String>  attachment   = new LinkedHashMap<>();
        Map<String, Integer> facets       = new LinkedHashMap<>();
        Integer              layer        = null;
        String               supersededBy = null;
        List<String>         replaces     = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line   line  = ctx.next();
            String key   = keyOf(line.content);
            String value = valueOf(line.content);
            if (key.startsWith("disposition-")) {
                disposition.put(key.substring("disposition-".length()), value);
            } else if (key.startsWith("attachment-")) {
                attachment.put(key.substring("attachment-".length()), value);
            } else if (key.startsWith("facet-")) {
                try {
                    facets.put(key.substring("facet-".length()), (int) Double.parseDouble(value));
                } catch (NumberFormatException ignored) {}
            } else {
                switch (key) {
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Personality(entityRef, disposition, attachment, facets,
                                          new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.Theme parseTheme(ParseContext ctx, Line blockLine) {
        String[]     parts          = blockLine.content.split("\\s+", 2);
        String       kind           = parts[0].substring(1);
        String       id             = parts.length > 1 ? parts[1] : "";
        String       themeType      = kind.equals("theme") ? "" : kind;
        String       description    = "";
        List<String> manifestsIn    = List.of();
        List<String> relates        = List.of();
        String       evidenceWeight = "";
        var          psychBlocks    = new ArrayList<BiomlBlock.Psych>();
        Integer      layer          = null;
        String       supersededBy   = null;
        List<String> replaces       = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line line = ctx.peek();
            if (line.content.equals("psych")) {
                ctx.next();
                psychBlocks.add(parsePsych(ctx, line.indent));
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "type" -> themeType = value;
                    case "description" -> description = parseMultiLine(ctx, line, value);
                    case "manifests-in" -> manifestsIn = parseCommaSeparated(value);
                    case "relates" -> relates = parseCommaSeparated(value);
                    case "evidence-weight" -> evidenceWeight = value;
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.Theme(kind, id, themeType, description, manifestsIn, relates,
                                    evidenceWeight, psychBlocks,
                                    new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static boolean hasAmbivalenceSubBlocks(ParseContext ctx, int blockIndent) {
        int nextPos = ctx.pos + 1;
        while (nextPos < ctx.lines.size()) {
            Line peeked = ctx.lines.get(nextPos);
            if (peeked.indent <= blockIndent) {break;}
            String trimmed = peeked.content.trim();
            if ("approach".equals(trimmed) || "avoidance".equals(trimmed)) {
                return true;
            }
            nextPos++;
        }
        return false;
    }

    private static BiomlBlock.AmbivalentTension parseAmbivalentTension(ParseContext ctx, Line blockLine) {
        String[]                          parts        = blockLine.content.split("\\s+", 2);
        String                            id           = parts.length > 1 ? parts[1] : "";
        String                            subject      = "";
        BiomlBlock.AmbivalentTension.Pole approach     = null;
        BiomlBlock.AmbivalentTension.Pole avoidance    = null;
        Integer                           layer        = null;
        String                            supersededBy = null;
        List<String>                      replaces     = List.of();

        while (ctx.hasMore() && ctx.peek().indent > blockLine.indent) {
            Line   line    = ctx.peek();
            String trimmed = line.content.trim();
            if ("approach".equals(trimmed)) {
                ctx.next();
                approach = parsePole(ctx, line.indent);
            } else if ("avoidance".equals(trimmed)) {
                ctx.next();
                avoidance = parsePole(ctx, line.indent);
            } else {
                ctx.next();
                String key   = keyOf(line.content);
                String value = valueOf(line.content);
                switch (key) {
                    case "subject" -> subject = value;
                    case "layer" -> {
                        try {layer = (int) Double.parseDouble(value);} catch (NumberFormatException ignored) {}
                    }
                    case "superseded-by" -> supersededBy = value;
                    case "replaces" -> replaces = parseCommaSeparated(value);
                }
            }
        }
        return new BiomlBlock.AmbivalentTension(id, subject, approach, avoidance,
                                                new BiomlBlock.BlockMeta(layer, supersededBy, replaces));
    }

    private static BiomlBlock.AmbivalentTension.Pole parsePole(ParseContext ctx, int parentIndent) {
        String description = "";
        Double pleasure    = null, arousal = null, dominance = null;
        while (ctx.hasMore() && ctx.peek().indent > parentIndent) {
            Line line = ctx.peek();
            ctx.next();
            String key   = keyOf(line.content);
            String value = valueOf(line.content);
            switch (key) {
                case "description" -> description = parseMultiLine(ctx, line, value);
                case "pad" -> {
                    String[] vals = value.split(",\\s*");
                    if (vals.length == 3) {
                        try {
                            pleasure  = Double.parseDouble(vals[0].trim());
                            arousal   = Double.parseDouble(vals[1].trim());
                            dominance = Double.parseDouble(vals[2].trim());
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        }
        return new BiomlBlock.AmbivalentTension.Pole(description, pleasure, arousal, dominance);
    }


    private static void skipBlock(ParseContext ctx, int parentIndent) {
        while (ctx.hasMore() && ctx.peek().indent > parentIndent) {
            ctx.next();
        }
    }


    private static BiomlBlock.Relationship parseRelationship(String content) {
        String rest = content.substring(2).trim();
        String[] parts = rest.split("\\s+", 2);
        String type = parts[0];
        String target = parts.length > 1 ? parts[1] : "";
        return new BiomlBlock.Relationship(type, target, Map.of());
    }

    private static String parseMultiLine(ParseContext ctx, Line descLine, String firstValue) {
        var sb            = new StringBuilder(firstValue);
        int contentIndent = descLine.indent + 2;
        while (ctx.hasMore() && ctx.peek().indent >= contentIndent && !ctx.peek().content.startsWith("@")) {
            if (!sb.isEmpty()) {sb.append("\n");}
            sb.append(ctx.next().content);
        }
        return sb.toString();
    }

    private static String keyOf(String content) {
        int colon = content.indexOf(':');
        if (colon < 0) return content.trim();
        return content.substring(0, colon).trim();
    }

    private static String valueOf(String content) {
        int colon = content.indexOf(':');
        if (colon < 0) return "";
        return content.substring(colon + 1).trim();
    }

    private static final List<String> COMPUTED_KEYS = List.of(
            "appraisal", "emotion", "caps-input", "evidence-weight");

    private static String computedKeyOf(String content) {
        int colon = content.indexOf(':');
        if (colon > 0) {
            String key = content.substring(0, colon).trim();
            if (COMPUTED_KEYS.contains(key)) return key;
        }
        for (String key : COMPUTED_KEYS) {
            if (content.startsWith(key + " ") || content.startsWith(key + "=")) {
                return key;
            }
        }
        return keyOf(content);
    }

    private static String computedValueOf(String content, String key) {
        int colon = content.indexOf(':');
        if (colon > 0 && content.substring(0, colon).trim().equals(key)) {
            return content.substring(colon + 1).trim();
        }
        if (content.startsWith(key + " ")) {
            return content.substring(key.length()).trim();
        }
        return valueOf(content);
    }

    private static String unquote(String value) {
        if (value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static List<String> parseCommaSeparated(String value) {
        var result = new ArrayList<String>();
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(unquote(trimmed));
            }
        }
        return result;
    }

    private static List<String> parseListValue(String value) {
        String v = value.trim();
        if (v.startsWith("[") && v.endsWith("]")) {
            v = v.substring(1, v.length() - 1);
        }
        return parseCommaSeparated(v);
    }

    private static Map<String, Double> parseKeyValuePairs(String value) {
        var result = new LinkedHashMap<String, Double>();
        var matcher = Pattern.compile("(\\S+?)=(\\S+)").matcher(value);
        while (matcher.find()) {
            try {
                result.put(matcher.group(1), Double.parseDouble(matcher.group(2)));
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }

    private static Map<String, Double> parseEmotionPairs(String value) {
        var result = new LinkedHashMap<String, Double>();
        var matcher = Pattern.compile("(\\S+?)\\((\\S+?)\\)").matcher(value);
        while (matcher.find()) {
            try {
                result.put(matcher.group(1), Double.parseDouble(matcher.group(2)));
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }

    private static String extractBlockId(String content, String prefix) {
        return content.substring(prefix.length()).trim();
    }
}
