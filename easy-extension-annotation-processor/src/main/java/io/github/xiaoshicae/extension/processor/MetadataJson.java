package io.github.xiaoshicae.extension.processor;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The metadata.json file as a whole. Reading only has to understand what {@link #write} produced; a JSON library on the
 * annotation processor path of every user is not worth it.
 */
final class MetadataJson {

    /** An entry of an existing file, with its JSON to write it back unchanged. */
    record Entry(String qualifiedName, String sourceCode, String json) {
    }

    private MetadataJson() {
    }

    /** No timestamp, and sorted by name: the same sources produce the same file, in whatever order they are compiled. */
    static String write(String version, Collection<ClassMetadata> classes, Collection<Entry> kept) {
        Map<String, String> objects = new TreeMap<>();
        for (ClassMetadata metadata : classes) {
            StringBuilder object = new StringBuilder();
            JsonWriter.writeClassMetadata(object, metadata, "    ");
            objects.put(metadata.qualifiedName(), object.toString());
        }
        kept.forEach(entry -> objects.put(entry.qualifiedName(), "    " + entry.json()));
        return "{\n  \"version\": " + JsonWriter.quote(version) + ",\n  \"classes\": [\n"
                + String.join(",\n", objects.values()) + "\n  ]\n}";
    }

    /** Entries by qualified name, in file order. */
    static Map<String, Entry> read(String json) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        int array = json.indexOf('[', Math.max(json.indexOf("\"classes\""), 0));
        int start = array < 0 ? -1 : json.indexOf('{', array);
        while (start >= 0) {
            int end = endOfObject(json, start);
            if (end < 0) {
                break;
            }
            String object = json.substring(start, end + 1);
            String qualifiedName = stringField(object, "qualifiedName");
            if (!qualifiedName.isEmpty()) {
                entries.put(qualifiedName, new Entry(qualifiedName, stringField(object, "sourceCode"), object));
            }
            start = json.indexOf('{', end);
        }
        return entries;
    }

    private static int endOfObject(String json, int start) {
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            switch (json.charAt(i)) {
                case '"' -> i = endOfString(json, i);
                case '{' -> depth++;
                case '}' -> {
                    if (--depth == 0) {
                        return i;
                    }
                }
                default -> {
                }
            }
        }
        return -1;
    }

    /** Index of the closing quote of the string opened at {@code start}. */
    private static int endOfString(String json, int start) {
        int i = start + 1;
        while (i < json.length() && json.charAt(i) != '"') {
            i += json.charAt(i) == '\\' ? 2 : 1;
        }
        return i;
    }

    /** Quotes inside of values are escaped, so {@code "key"} only ever matches the key itself. */
    private static String stringField(String object, String key) {
        String prefix = "\"" + key + "\": \"";
        int start = object.indexOf(prefix);
        if (start < 0) {
            return "";
        }
        int open = start + prefix.length() - 1;
        return unescape(object.substring(open + 1, endOfString(object, open)));
    }

    private static String unescape(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\') {
                result.append(c);
                continue;
            }
            char escaped = value.charAt(++i);
            switch (escaped) {
                case 'n' -> result.append('\n');
                case 'r' -> result.append('\r');
                case 't' -> result.append('\t');
                case 'b' -> result.append('\b');
                case 'f' -> result.append('\f');
                case 'u' -> {
                    result.append((char) Integer.parseInt(value.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> result.append(escaped);
            }
        }
        return result.toString();
    }
}
