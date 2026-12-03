package app.pochette.tv.roles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/** Every built-in theme (themes/ID/theme.json) must load: colours, fonts, all text keys, lengths that fit the TV, known placeholders. */
public final class PackTest {
    public static void main(String[] args) throws Exception {
        int themes = 0, fails = 0;
        try (Stream<Path> dirs = Files.list(Paths.get("themes"))) {
            for (Path d : (Iterable<Path>) dirs.filter(Files::isDirectory).sorted()::iterator) {
                themes++;
                try {
                    Theme t = Theme.parse(new String(Files.readAllBytes(d.resolve("theme.json")), "UTF-8"));
                    Pack p = t.pack;
                    if (!d.getFileName().toString().equals(p.id)) throw new IllegalArgumentException("folder must be themes/" + p.id);
                    if (!p.f("exile.title", "n", "Marc").contains("Marc")) throw new IllegalArgumentException("exile.title without {n}");
                    if (!p.phoneJson().startsWith("{\"id\":")) throw new IllegalArgumentException("phone JSON");
                    if (new Pack.Reader(p.phoneJson()).value() == null) throw new IllegalArgumentException("phone JSON unreadable");
                    if (new Pack.Reader(t.colorsJson()).value() == null) throw new IllegalArgumentException("colours JSON unreadable");
                    Theme back = Theme.read(t.write());                       // export then import gives the same theme
                    if (!back.json().equals(t.json()) || back.color("bg") != t.color("bg")) throw new IllegalArgumentException("export/import changed the theme");
                } catch (IllegalArgumentException e) {
                    fails++;
                    System.out.println("FAIL " + d.getFileName() + ": " + e.getMessage());
                }
            }
        }
        try { Theme.parse(new String(Files.readAllBytes(Paths.get("res/raw/theme_base.json")), "UTF-8")); themes++; }    // base of « Nouveau thème »
        catch (IllegalArgumentException e) { fails++; System.out.println("FAIL theme_base.json: " + e.getMessage()); }
        // the checker itself catches mistakes
        expectFail("{\"id\":\"x\",\"texts\":{},\"questions\":[\"a\",\"b\",\"c\"]}", "missing");
        expectFail("{\"id\":\"x\",\"texts\":{\"title\":\"a\",\"title\":\"b\"}}", "duplicate");
        expectFail("{\"format\":1,\"id\":\"x\",\"name\":\"X\",\"colors\":{\"bg\":\"red\"},\"texts\":{},\"questions\":[]}", "colors.bg");
        try { Theme.read("not a zip".getBytes("UTF-8")); System.out.println("FAIL a broken file was accepted"); System.exit(1); }
        catch (IllegalArgumentException e) { /* expected */ }
        if (fails > 0 || themes == 0) { System.out.println(themes == 0 ? "FAIL no theme found" : ""); System.exit(1); }
        System.out.println("OK " + themes + " theme(s)");
    }

    static void expectFail(String json, String word) {
        try {
            if (json.contains("\"format\"")) Theme.parse(json); else Pack.parse(json);
            System.out.println("FAIL a broken theme was accepted");
            System.exit(1);
        } catch (IllegalArgumentException e) {
            if (!e.getMessage().contains(word)) { System.out.println("FAIL wrong message: " + e.getMessage()); System.exit(1); }
        }
    }
}
