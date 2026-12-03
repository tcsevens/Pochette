package app.pochette.tv.roles;

/**
 * Fixed numbers and tables of the hidden-role game. Pure Java: no Android, no Sonos, so the engine can be
 * tested from the command line and moved to a standalone app later.
 */
public final class Rules {
    private Rules() {}

    public static final int MIN_PLAYERS = 5, MAX_PLAYERS = 10;

    /** Cards in a fresh deck. */
    public static final int FAMILY_CARDS = 6, INFORMANT_CARDS = 11;

    /** Cards on the board that end the game. */
    public static final int FAMILY_TO_WIN = 5, INFORMANT_TO_WIN = 6;

    /** From this many informant cards, electing the hidden chief as Parrain wins for the informants. */
    public static final int CHIEF_DANGER = 3;

    /** From this many informant cards, the Parrain may ask for the Omertà (veto). */
    public static final int OMERTA_FROM = 5;

    /** Refusals in a row that make the top card of the deck pass on its own. */
    public static final int MAX_REFUSALS = 3;

    /**
     * At this many living players or fewer, the last Consigliere may be proposed as Parrain again
     * (only the last Parrain stays ineligible). Taken from the reference rules: "5 or 6 players".
     */
    public static final int SMALL_TABLE = 6;

    /** Role cards of the game. */
    public enum Role {
        FAMILY, INFORMANT, CHIEF;

        public boolean informant() { return this != FAMILY; }
    }

    /** The two kinds of business card. */
    public enum Card {
        FAMILY, INFORMANT;

        public char code() { return this == FAMILY ? 'F' : 'I'; }

        public static Card of(char c) {
            if (c == 'F') return FAMILY;
            if (c == 'I') return INFORMANT;
            throw new IllegalArgumentException("card " + c);
        }
    }

    /** Powers printed on the informant board. */
    public enum Power { NONE, FILATURE, RENSEIGNEMENT, SUCCESSION, EXECUTION }

    /** Informants (not counting the chief) for a table of {@code players}. */
    public static int informants(int players) {
        check(players);
        return (players - 3) / 2;
    }

    /** True when the chief does not know the other informants (7 players and more). */
    public static boolean chiefBlind(int players) {
        check(players);
        return players >= 7;
    }

    /**
     * Power unlocked by the n-th informant card (1-based). The sixth card ends the game and has no power.
     * Only the first three slots differ with the number of players.
     */
    public static Power power(int players, int informantCards) {
        check(players);
        switch (informantCards) {
            case 1: return players >= 9 ? Power.FILATURE : Power.NONE;
            case 2: return players >= 7 ? Power.FILATURE : Power.NONE;
            case 3: return players >= 7 ? Power.SUCCESSION : Power.RENSEIGNEMENT;
            case 4:
            case 5: return Power.EXECUTION;
            default: return Power.NONE;
        }
    }

    static void check(int players) {
        if (players < MIN_PLAYERS || players > MAX_PLAYERS)
            throw new IllegalArgumentException("players " + players);
    }
}
