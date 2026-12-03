package app.pochette.tv.roles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A theme pack: every themed text of the game (names of the sides, cards, powers, exile, endings, questions), with
 * no code. Rules and screens stay the same for every pack. File format (JSON):
 * <pre>
 * { "id": "mafia", "version": 1,
 *   "texts": { "key": "texte" | {"fr": "…", "en": "…", "es": "…"}, … },
 *   "questions": [ "texte" | {"fr": …}, … ] }
 * </pre>
 * Texts may hold placeholders: {c} Consigliere, {p} Parrain, {t} target, {n} name, {others} names.
 * Pure Java (own small JSON reader) so packs are checked by the command-line tests.
 */
public final class Pack {
    /** Every key a pack must define, with its longest allowed length (so it fits the TV) and allowed placeholders. */
    public static final Object[][] KEYS = {
            {"title", 30, ""}, {"story", 220, ""}, {"welcome", 40, ""},
            {"role.family", 24, ""}, {"role.informant", 24, ""}, {"role.chief", 24, ""},
            {"role.family.goal", 200, ""}, {"role.informant.goal", 200, ""}, {"role.chief.goal", 200, ""},
            {"side.family", 24, ""}, {"side.informant", 24, ""},
            {"leader", 20, ""}, {"second", 20, ""}, {"leader.a", 24, ""}, {"second.a", 24, ""},
            {"role.chief.the", 30, ""}, {"decisive.warning", 120, "t"},
            {"card.family", 16, ""}, {"card.informant", 16, ""}, {"card.family.motto", 24, ""}, {"card.informant.motto", 60, ""},
            {"card.back", 16, ""}, {"lobby.card", 20, ""}, {"card.back.letter", 2, ""},
            {"board.family", 24, ""}, {"board.informant", 24, ""}, {"board.family.win", 24, ""}, {"board.informant.win", 30, ""},
            {"board.danger", 60, ""},
            {"ritual.close.sub", 50, ""}, {"ritual.look", 40, ""}, {"ritual.shut", 40, ""},
            {"ritual.explain", 300, ""}, {"ritual.explain.blind", 360, ""}, {"ritual.blind.hint", 60, ""},
            {"power.filature", 20, ""}, {"power.filature.board", 30, ""}, {"power.filature.phone", 160, ""},
            {"power.filature.button", 24, ""}, {"power.filature.tv", 70, "c"}, {"power.filature.report", 30, ""},
            {"power.filature.found", 120, ""}, {"power.filature.clean", 120, ""},
            {"power.renseignement", 20, ""}, {"power.renseignement.board", 30, ""}, {"power.renseignement.phone", 160, ""},
            {"power.renseignement.tv", 70, "c"},
            {"power.succession", 20, ""}, {"power.succession.board", 30, ""}, {"power.succession.phone", 160, ""},
            {"power.succession.button", 24, ""}, {"power.succession.tv", 70, "c"}, {"power.succession.intent", 70, "ct"},
            {"power.execution", 20, ""}, {"power.execution.board", 30, ""}, {"power.execution.phone", 160, ""},
            {"power.execution.button", 24, ""}, {"power.execution.tv", 70, "c"}, {"power.execution.intent", 70, "ct"},
            {"power.veto", 20, ""}, {"power.veto.the", 24, ""}, {"power.veto.button", 30, ""}, {"power.veto.ask", 50, "p"}, {"power.veto.explain", 200, "cp"},
            {"exile.title", 50, "n"}, {"exile.again", 60, "n,others"}, {"exile.sub", 140, "n"}, {"exile.again.sub", 140, "n,others"}, {"exile.phone.sub", 140, ""},
            {"exile.gone", 16, ""}, {"exile.phone", 40, ""},
            {"end.family", 40, ""}, {"end.informant", 40, ""}, {"end.family.cards", 80, ""}, {"end.chief.executed", 80, ""},
            {"end.informant.cards", 80, ""}, {"end.chief.elected", 80, ""},
    };
    static final String[] LANGS = {"fr", "en", "es"};

    public final String id;
    public final int version;
    private final Map<String, Map<String, String>> texts;
    private final List<Map<String, String>> questions;
    private String lang = "fr";

    private Pack(String id, int version, Map<String, Map<String, String>> texts, List<Map<String, String>> questions) {
        this.id = id;
        this.version = version;
        this.texts = texts;
        this.questions = questions;
    }

    /** Reads and checks a pack; throws IllegalArgumentException with every problem found. */
    @SuppressWarnings("unchecked")
    public static Pack parse(String json) {
        Object root = new Reader(json).value();
        if (!(root instanceof Map)) throw new IllegalArgumentException("pack: not a JSON object");
        Map<String, Object> m = (Map<String, Object>) root;
        List<String> err = new ArrayList<>();
        String id = m.get("id") instanceof String ? (String) m.get("id") : "";
        if (!id.matches("[a-z0-9_]{1,24}")) err.add("id: lowercase letters, digits or _ (1 to 24)");
        int version = m.get("version") instanceof Double ? (int) (double) (Double) m.get("version") : 0;
        Map<String, Map<String, String>> texts = new LinkedHashMap<>();
        if (m.get("texts") instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m.get("texts")).entrySet()) {
                Map<String, String> v = localized(e.getValue());
                if (v == null) err.add(e.getKey() + ": text or {\"fr\": …}");
                else texts.put(e.getKey(), v);
            }
        } else err.add("texts: missing");
        List<Map<String, String>> qs = new ArrayList<>();
        if (m.get("questions") instanceof List) {
            for (Object o : (List<Object>) m.get("questions")) {
                Map<String, String> v = localized(o);
                if (v == null) err.add("questions: text or {\"fr\": …}");
                else qs.add(v);
            }
        }
        if (qs.size() < 3) err.add("questions: at least 3");
        for (Object[] k : KEYS) {
            String key = (String) k[0];
            Map<String, String> v = texts.get(key);
            if (v == null) { err.add(key + ": missing"); continue; }
            for (Map.Entry<String, String> l : v.entrySet()) {
                String t = l.getValue();
                if (t.length() > (Integer) k[1]) err.add(key + " (" + l.getKey() + "): longer than " + k[1]);
                for (String ph : placeholders(t)) if (!allowed((String) k[2], ph)) err.add(key + " (" + l.getKey() + "): unknown {" + ph + "}");
            }
        }
        for (Map<String, String> q : qs) for (String t : q.values()) {
            if (t.length() > 70) err.add("question longer than 70: " + t);
            for (String ph : placeholders(t)) if (!ph.equals("c") && !ph.equals("p")) err.add("question: unknown {" + ph + "}");
        }
        if (!err.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (String e : err) b.append(b.length() > 0 ? "; " : "").append(e);   // String.join is API 26: Android 7 lacks it
            throw new IllegalArgumentException("pack " + id + ": " + b);
        }
        return new Pack(id, version, texts, qs);
    }

    private static boolean allowed(String spec, String ph) {
        if (spec.contains(",")) { for (String a : spec.split(",")) if (a.equals(ph)) return true; return false; }
        return ph.length() == 1 && spec.contains(ph);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> localized(Object o) {
        Map<String, String> v = new LinkedHashMap<>();
        if (o instanceof String) { v.put("fr", (String) o); return v; }
        if (!(o instanceof Map)) return null;
        for (Map.Entry<String, Object> e : ((Map<String, Object>) o).entrySet()) {
            if (!(e.getValue() instanceof String)) return null;
            v.put(e.getKey(), (String) e.getValue());
        }
        return v.containsKey("fr") ? v : null;
    }

    static List<String> placeholders(String t) {
        List<String> out = new ArrayList<>();
        for (int i = t.indexOf('{'); i >= 0; i = t.indexOf('{', i + 1)) {
            int j = t.indexOf('}', i);
            if (j < 0) break;
            out.add(t.substring(i + 1, j));
        }
        return out;
    }

    /** Language of the texts ("fr", "en", "es"); missing translations fall back to French. */
    public Pack lang(String l) { lang = l; return this; }

    /** The language the texts are given in (fr, en or es). */
    public String lang() { return lang; }

    /** Text of {@code key}, or the key itself when the pack lacks it. */
    public String s(String key) {
        Map<String, String> v = texts.get(key);
        if (v == null) return key;
        String t = v.get(lang);
        return t != null ? t : v.get("fr");
    }

    /** Text with its placeholders filled: {@code f("exile.title", "n", "Marc")}. */
    public String f(String key, String... kv) { return fill(s(key), kv); }

    static String fill(String t, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) t = t.replace("{" + kv[i] + "}", kv[i + 1]);
        return t;
    }

    /** Replaces every {@code {@key}} of an app sentence with the pack's text: "{c} choisit {@second.a}". */
    public String expand(String t) {
        int i;
        while ((i = t.indexOf("{@")) >= 0) {
            int j = t.indexOf('}', i);
            if (j < 0) break;
            t = t.substring(0, i) + s(t.substring(i + 2, j)) + t.substring(j + 1);
        }
        return t;
    }

    public int questionCount() { return questions.size(); }

    public String question(int i, String consigliere, String parrain) {
        Map<String, String> v = questions.get(i);
        String t = v.get(lang) != null ? v.get(lang) : v.get("fr");
        return fill(t, "c", consigliere, "p", parrain);
    }

    /** Every text in the current language, for the phone page: {"texts":{…},"questions":[…]}. */
    public String phoneJson() {
        StringBuilder b = new StringBuilder("{\"id\":").append(str(id)).append(",\"texts\":{");
        boolean first = true;
        for (String k : texts.keySet()) {
            b.append(first ? "" : ",").append(str(k)).append(':').append(str(s(k)));
            first = false;
        }
        b.append("},\"questions\":[");
        for (int i = 0; i < questions.size(); i++) b.append(i > 0 ? "," : "").append(str(question(i, "{c}", "{p}")));
        return b.append("]}").toString();
    }

    public List<String> keys() { return Collections.unmodifiableList(new ArrayList<>(texts.keySet())); }

    static String str(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }

    // ------------------------------------------------------------------ small JSON reader

    static final class Reader {
        private final String s;
        private int i;

        Reader(String s) { this.s = s; }

        Object value() {
            ws();
            if (i >= s.length()) throw err("end of text");
            char ch = s.charAt(i);
            if (ch == '{') return object();
            if (ch == '[') return array();
            if (ch == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int j = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (j == i) throw err("unexpected '" + ch + "'");
            return Double.parseDouble(s.substring(j, i));
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws();
                if (peek() != '"') throw err("expected a key");
                String k = string();
                ws();
                if (peek() != ':') throw err("expected ':'");
                i++;
                if (m.containsKey(k)) throw err("duplicate key " + k);
                m.put(k, value());
                ws();
                char ch = peek();
                i++;
                if (ch == '}') return m;
                if (ch != ',') throw err("expected ',' or '}'");
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (peek() == ']') { i++; return l; }
            while (true) {
                l.add(value());
                ws();
                char ch = peek();
                i++;
                if (ch == ']') return l;
                if (ch != ',') throw err("expected ',' or ']'");
            }
        }

        private String string() {
            StringBuilder b = new StringBuilder();
            i++;
            while (i < s.length()) {
                char ch = s.charAt(i++);
                if (ch == '"') return b.toString();
                if (ch != '\\') { b.append(ch); continue; }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: b.append(e);
                }
            }
            throw err("unfinished text");
        }

        private char peek() { return i < s.length() ? s.charAt(i) : '\0'; }

        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        private IllegalArgumentException err(String what) {
            int line = 1;
            for (int k = 0; k < Math.min(i, s.length()); k++) if (s.charAt(k) == '\n') line++;
            return new IllegalArgumentException("pack JSON, line " + line + ": " + what);
        }
    }
}
