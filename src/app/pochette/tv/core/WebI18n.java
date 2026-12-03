package app.pochette.tv.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Translates a French web page (served to phones) with a table of fragments: "french TAB english TAB spanish" per line. */
public final class WebI18n {
    private WebI18n() { }

    /** Returns the page in the current language ({@link T#lang()}); French pages come back untouched. */
    public static String apply(String html, String tsv) {
        int l = T.lang();
        if (l == T.FR || html == null || tsv == null) return html;
        List<String[]> rows = new ArrayList<String[]>();
        for (String line : tsv.split("\n")) {
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] r = line.replace("\r", "").split("\t", -1);
            if (r.length == 3 && r[0].length() > 0) rows.add(r);
        }
        Collections.sort(rows, new Comparator<String[]>() {      // longest first, so a short fragment never cuts a longer one
            @Override public int compare(String[] a, String[] b) { return b[0].length() - a[0].length(); }
        });
        for (String[] r : rows) html = html.replace(r[0], r[l]);
        return html;
    }
}
