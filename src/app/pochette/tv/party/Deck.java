package app.pochette.tv.party;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Remembers what each game has already shown, across games: a deck deals what has not been seen yet, and once
 * everything has been seen it is shuffled again from the start. Items are known by their text, so a list that
 * grows (new words, the owner's own cards) simply brings new unseen items.
 */
public final class Deck {
    private Deck() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("decks", Context.MODE_PRIVATE); }

    /** Indexes of {@code items}: those not seen yet first (shuffled), then the seen ones (shuffled). */
    public static List<Integer> order(Context c, String key, String[] items) {
        Set<String> seen = prefs(c).getStringSet(key, new HashSet<String>());
        List<Integer> fresh = new ArrayList<Integer>(), old = new ArrayList<Integer>();
        for (int i = 0; i < items.length; i++) (seen.contains(items[i]) ? old : fresh).add(i);
        if (fresh.isEmpty()) {                          // everything was seen: a new round of the whole deck
            prefs(c).edit().remove(key).apply();
            fresh = old; old = new ArrayList<Integer>();
        }
        Collections.shuffle(fresh);
        Collections.shuffle(old);
        fresh.addAll(old);
        return fresh;
    }

    /** The item was shown. */
    public static void seen(Context c, String key, String item) {
        SharedPreferences p = prefs(c);
        Set<String> s = new HashSet<String>(p.getStringSet(key, new HashSet<String>()));
        if (s.add(item)) p.edit().putStringSet(key, s).apply();
    }
}
