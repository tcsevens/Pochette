package app.pochette.tv.roles;

import app.pochette.tv.roles.Rules.Card;
import app.pochette.tv.roles.Rules.Power;
import app.pochette.tv.roles.Rules.Role;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * State and rules of one game of « Les Consiglieri ». Players are seats 0..n-1; names, phones and screens live
 * elsewhere. Every action checks the phase and its arguments and throws on a wrong call, so the server can trust
 * the state after a successful call. Talking time (deliberation, announce then confirm) is up to the UI: the
 * engine only says when a choice is decisive.
 */
public final class Game {

    /** What the game is waiting for. */
    public enum Phase {
        /** The Consigliere proposes a Parrain. */
        NOMINATION,
        /** Every living player votes yes or no. */
        VOTE,
        /** The Consigliere drew three cards and discards one in secret. */
        DISCARD,
        /** The Parrain keeps one of the two cards, or asks for the Omertà. */
        ENACT,
        /** The Parrain asked for the Omertà; the Consigliere accepts or refuses. */
        OMERTA,
        /** The Consigliere must use the power just unlocked. */
        POWER,
        /** Someone won. */
        OVER
    }

    /** Why the game ended. */
    public enum Outcome {
        NONE(false), FAMILY_CARDS(false), CHIEF_EXECUTED(false), INFORMANT_CARDS(true), CHIEF_ELECTED(true);

        /** True when the informants won. */
        public final boolean informants;

        Outcome(boolean informants) { this.informants = informants; }
    }

    final int n;
    final Role[] roles;
    final boolean[] alive;
    final Random rnd;

    final List<Card> deck = new ArrayList<>();
    final List<Card> discardPile = new ArrayList<>();
    int familyCards, informantCards, refusals;

    Phase phase = Phase.NOMINATION;
    Outcome outcome = Outcome.NONE;
    int round = 1;

    /** Current Consigliere, the seat of the normal rotation, and a Consigliere named by Succession (or -1). */
    int consigliere, rotation, special = -1;
    int nominee = -1;
    /** Last elected pair, ineligible as Parrain next time (-1: none). */
    int lastConsigliere = -1, lastParrain = -1;

    /** Votes of the current election: 0 not yet, 1 yes, 2 no. Kept after the count for the reveal. */
    final byte[] votes;
    boolean lastVotePassed;

    final List<Card> hand = new ArrayList<>();
    boolean omertaRefused;
    Power power = Power.NONE;
    final boolean[] followed;
    /** Last card placed and whether the deck placed it on its own (third refusal). */
    Card lastPlaced;
    boolean lastPlacedByDeck;

    Game(int n, Random rnd) {
        Rules.check(n);
        this.n = n;
        this.rnd = rnd;
        roles = new Role[n];
        alive = new boolean[n];
        votes = new byte[n];
        followed = new boolean[n];
    }

    /** New game: deals roles and shuffles the deck. The first Consigliere is drawn at random. */
    public static Game create(int players, Random rnd) {
        Game g = new Game(players, rnd);
        List<Role> pool = new ArrayList<>();
        pool.add(Role.CHIEF);
        for (int i = 0; i < Rules.informants(players); i++) pool.add(Role.INFORMANT);
        while (pool.size() < players) pool.add(Role.FAMILY);
        Collections.shuffle(pool, rnd);
        for (int i = 0; i < players; i++) {
            g.roles[i] = pool.get(i);
            g.alive[i] = true;
        }
        for (int i = 0; i < Rules.FAMILY_CARDS; i++) g.deck.add(Card.FAMILY);
        for (int i = 0; i < Rules.INFORMANT_CARDS; i++) g.deck.add(Card.INFORMANT);
        Collections.shuffle(g.deck, rnd);
        g.consigliere = g.rotation = rnd.nextInt(players);
        return g;
    }

    // ---------------------------------------------------------------- reading the state

    public int players() { return n; }
    public Phase phase() { return phase; }
    public Outcome outcome() { return outcome; }
    public int round() { return round; }
    public Role role(int seat) { return roles[seat]; }
    public boolean alive(int seat) { return alive[seat]; }
    public int consigliere() { return consigliere; }
    /** Proposed or elected Parrain of this round, -1 before the nomination. */
    public int nominee() { return nominee; }
    public int lastConsigliere() { return lastConsigliere; }
    public int lastParrain() { return lastParrain; }
    public int familyCards() { return familyCards; }
    public int informantCards() { return informantCards; }
    public int refusals() { return refusals; }
    public int deckSize() { return deck.size(); }
    public int discardSize() { return discardPile.size(); }
    /** Power waiting to be used, or NONE. */
    public Power pendingPower() { return phase == Phase.POWER ? power : Power.NONE; }
    public Card lastPlaced() { return lastPlaced; }
    public boolean lastPlacedByDeck() { return lastPlacedByDeck; }
    public boolean followed(int seat) { return followed[seat]; }

    /** Cards in the hand of the Consigliere (DISCARD) or of the Parrain (ENACT, OMERTA). Copy. */
    public List<Card> hand() { return new ArrayList<>(hand); }

    public int alivePlayers() {
        int c = 0;
        for (boolean a : alive) if (a) c++;
        return c;
    }

    /** 1 yes, 2 no, 0 not voted (or dead). */
    public int vote(int seat) { return votes[seat]; }
    public int votesCast() {
        int c = 0;
        for (int i = 0; i < n; i++) if (alive[i] && votes[i] != 0) c++;
        return c;
    }
    public boolean lastVotePassed() { return lastVotePassed; }

    /** Seats an informant or the chief knows as allies. Family players know nobody. */
    public List<Integer> allies(int seat) {
        List<Integer> out = new ArrayList<>();
        Role r = roles[seat];
        if (!r.informant()) return out;
        if (r == Role.CHIEF && Rules.chiefBlind(n)) return out;
        for (int i = 0; i < n; i++) if (i != seat && roles[i].informant()) out.add(i);
        return out;
    }

    /** Players the Consigliere may propose as Parrain. */
    public List<Integer> eligibleNominees() {
        List<Integer> out = new ArrayList<>();
        boolean small = alivePlayers() <= Rules.SMALL_TABLE;
        for (int i = 0; i < n; i++) {
            if (!alive[i] || i == consigliere || i == lastParrain) continue;
            if (i == lastConsigliere && !small) continue;
            out.add(i);
        }
        return out;
    }

    /**
     * True when the nomination of this round is decisive: electing the chief would end the game.
     * The UI then announces the choice and waits for a confirmation before the vote.
     */
    public boolean decisiveNomination() { return informantCards >= Rules.CHIEF_DANGER; }

    /** True when the next failed vote lets the deck decide. */
    public boolean lastChance() { return refusals == Rules.MAX_REFUSALS - 1; }

    /** True when the Parrain may ask for the Omertà now. */
    public boolean omertaAvailable() {
        return phase == Phase.ENACT && informantCards >= Rules.OMERTA_FROM && !omertaRefused;
    }

    /** Top three cards of the deck (Renseignement). Only during that power. */
    public List<Card> peek() {
        need(Phase.POWER);
        if (power != Power.RENSEIGNEMENT) throw new IllegalStateException("no Renseignement");
        return new ArrayList<>(deck.subList(0, 3));
    }

    /** Seats that Filature may target. */
    public List<Integer> filatureTargets() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (alive[i] && i != consigliere && !followed[i]) out.add(i);
        return out;
    }

    /** Seats that Succession or Exécution may target: any living player but the Consigliere. */
    public List<Integer> otherLivingPlayers() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (alive[i] && i != consigliere) out.add(i);
        return out;
    }

    // ---------------------------------------------------------------- actions

    /** The Consigliere proposes {@code seat} as Parrain. */
    public void nominate(int seat) {
        need(Phase.NOMINATION);
        if (!eligibleNominees().contains(seat)) throw new IllegalArgumentException("not eligible: " + seat);
        nominee = seat;
        java.util.Arrays.fill(votes, (byte) 0);
        phase = Phase.VOTE;
    }

    /**
     * A living player votes. A vote may change until the last one comes in; the last vote counts the election.
     * Returns true when this vote closed the election.
     */
    public boolean vote(int seat, boolean yes) {
        need(Phase.VOTE);
        if (!alive[seat]) throw new IllegalArgumentException("dead player votes: " + seat);
        votes[seat] = (byte) (yes ? 1 : 2);
        if (votesCast() < alivePlayers()) return false;
        count();
        return true;
    }

    private void count() {
        int yes = 0;
        for (int i = 0; i < n; i++) if (alive[i] && votes[i] == 1) yes++;
        lastVotePassed = yes * 2 > alivePlayers();
        if (!lastVotePassed) {
            refuse();
            return;
        }
        refusals = 0;
        if (informantCards >= Rules.CHIEF_DANGER && roles[nominee] == Role.CHIEF) {
            end(Outcome.CHIEF_ELECTED);
            return;
        }
        lastConsigliere = consigliere;
        lastParrain = nominee;
        refill();
        hand.clear();
        for (int i = 0; i < 3; i++) hand.add(deck.remove(0));
        phase = Phase.DISCARD;
    }

    /** The Consigliere discards the card at {@code index} (0..2) of the hand. */
    public void discard(int index) {
        need(Phase.DISCARD);
        discardPile.add(hand.remove(index));
        omertaRefused = false;
        phase = Phase.ENACT;
    }

    /** The Parrain keeps the card at {@code index} (0..1); the other one is discarded. */
    public void enact(int index) {
        need(Phase.ENACT);
        Card kept = hand.remove(index);
        discardPile.addAll(hand);
        hand.clear();
        place(kept, false);
    }

    /** The Parrain asks to bury both cards. */
    public void askOmerta() {
        if (!omertaAvailable()) throw new IllegalStateException("Omertà not available");
        phase = Phase.OMERTA;
    }

    /** The Consigliere answers the Omertà. Accepted: both cards are discarded and it counts as a refusal. */
    public void answerOmerta(boolean accept) {
        need(Phase.OMERTA);
        if (!accept) {
            omertaRefused = true;
            phase = Phase.ENACT;
            return;
        }
        discardPile.addAll(hand);
        hand.clear();
        refuse();
    }

    /** Filature: returns true when the target is on the informants' side (the chief included). */
    public boolean filature(int seat) {
        needPower(Power.FILATURE);
        if (!filatureTargets().contains(seat)) throw new IllegalArgumentException("cannot follow " + seat);
        followed[seat] = true;
        boolean informant = roles[seat].informant();
        nextRound();
        return informant;
    }

    /** Renseignement: the Consigliere has seen {@link #peek()}; the round goes on. */
    public void renseignementDone() {
        needPower(Power.RENSEIGNEMENT);
        nextRound();
    }

    /** Succession: {@code seat} is the next Consigliere; the rotation then resumes after the current one. */
    public void succession(int seat) {
        needPower(Power.SUCCESSION);
        if (!otherLivingPlayers().contains(seat)) throw new IllegalArgumentException("cannot name " + seat);
        special = seat;
        nextRound();
    }

    /** Exécution: the player leaves the game. Executing the chief wins for the family. */
    public void execution(int seat) {
        needPower(Power.EXECUTION);
        if (!otherLivingPlayers().contains(seat)) throw new IllegalArgumentException("cannot execute " + seat);
        alive[seat] = false;
        if (roles[seat] == Role.CHIEF) {
            end(Outcome.CHIEF_EXECUTED);
            return;
        }
        nextRound();
    }

    // ---------------------------------------------------------------- internals

    private void refuse() {
        refusals++;
        if (refusals < Rules.MAX_REFUSALS) {
            nextRound();
            return;
        }
        // The deck decides: top card, no power, term limits forgotten.
        refusals = 0;
        lastConsigliere = lastParrain = -1;
        refill();
        place(deck.remove(0), true);
    }

    private void place(Card card, boolean byDeck) {
        lastPlaced = card;
        lastPlacedByDeck = byDeck;
        if (card == Card.FAMILY) {
            familyCards++;
            if (familyCards >= Rules.FAMILY_TO_WIN) { end(Outcome.FAMILY_CARDS); return; }
        } else {
            informantCards++;
            if (informantCards >= Rules.INFORMANT_TO_WIN) { end(Outcome.INFORMANT_CARDS); return; }
        }
        refill();
        Power p = byDeck || card == Card.FAMILY ? Power.NONE : Rules.power(n, informantCards);
        if (p == Power.NONE) {
            nextRound();
            return;
        }
        power = p;
        phase = Phase.POWER;
    }

    /** Shuffles the discard pile back when fewer than three cards are left. */
    private void refill() {
        if (deck.size() >= 3) return;
        deck.addAll(discardPile);
        discardPile.clear();
        Collections.shuffle(deck, rnd);
    }

    private void nextRound() {
        power = Power.NONE;
        nominee = -1;
        hand.clear();
        if (special >= 0) {
            consigliere = special;
            special = -1;
        } else {
            rotation = nextAlive(rotation);
            consigliere = rotation;
        }
        round++;
        phase = Phase.NOMINATION;
    }

    int nextAlive(int seat) {
        for (int k = 1; k <= n; k++) {
            int s = (seat + k) % n;
            if (alive[s]) return s;
        }
        throw new IllegalStateException("nobody alive");
    }

    private void end(Outcome o) {
        outcome = o;
        phase = Phase.OVER;
        power = Power.NONE;
    }

    private void need(Phase p) {
        if (phase != p) throw new IllegalStateException("phase " + phase + ", expected " + p);
    }

    private void needPower(Power p) {
        need(Phase.POWER);
        if (power != p) throw new IllegalStateException("power " + power + ", expected " + p);
    }

    // ---------------------------------------------------------------- save and resume

    /** Whole state as plain text, one key=value per line. */
    public String save() {
        StringBuilder b = new StringBuilder();
        b.append("v=1\n");
        b.append("n=").append(n).append('\n');
        StringBuilder r = new StringBuilder(), a = new StringBuilder(), v = new StringBuilder(), f = new StringBuilder();
        for (int i = 0; i < n; i++) {
            r.append(roles[i] == Role.FAMILY ? 'F' : roles[i] == Role.INFORMANT ? 'I' : 'C');
            a.append(alive[i] ? '1' : '0');
            v.append((char) ('0' + votes[i]));
            f.append(followed[i] ? '1' : '0');
        }
        b.append("roles=").append(r).append('\n');
        b.append("alive=").append(a).append('\n');
        b.append("votes=").append(v).append('\n');
        b.append("followed=").append(f).append('\n');
        b.append("deck=").append(cards(deck)).append('\n');
        b.append("discard=").append(cards(discardPile)).append('\n');
        b.append("hand=").append(cards(hand)).append('\n');
        b.append("family=").append(familyCards).append('\n');
        b.append("informant=").append(informantCards).append('\n');
        b.append("refusals=").append(refusals).append('\n');
        b.append("phase=").append(phase.name()).append('\n');
        b.append("outcome=").append(outcome.name()).append('\n');
        b.append("round=").append(round).append('\n');
        b.append("consigliere=").append(consigliere).append('\n');
        b.append("rotation=").append(rotation).append('\n');
        b.append("special=").append(special).append('\n');
        b.append("nominee=").append(nominee).append('\n');
        b.append("lastConsigliere=").append(lastConsigliere).append('\n');
        b.append("lastParrain=").append(lastParrain).append('\n');
        b.append("lastVotePassed=").append(lastVotePassed).append('\n');
        b.append("omertaRefused=").append(omertaRefused).append('\n');
        b.append("power=").append(power.name()).append('\n');
        b.append("lastPlaced=").append(lastPlaced == null ? "" : String.valueOf(lastPlaced.code())).append('\n');
        b.append("lastPlacedByDeck=").append(lastPlacedByDeck).append('\n');
        return b.toString();
    }

    /** Rebuilds a game from {@link #save()}. The random generator is only used for later reshuffles. */
    public static Game load(String text, Random rnd) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) m.put(line.substring(0, eq), line.substring(eq + 1));
        }
        if (!"1".equals(m.get("v"))) throw new IllegalArgumentException("unknown save version");
        Game g = new Game(Integer.parseInt(m.get("n")), rnd);
        String r = m.get("roles"), a = m.get("alive"), v = m.get("votes"), f = m.get("followed");
        for (int i = 0; i < g.n; i++) {
            char c = r.charAt(i);
            g.roles[i] = c == 'F' ? Role.FAMILY : c == 'I' ? Role.INFORMANT : Role.CHIEF;
            g.alive[i] = a.charAt(i) == '1';
            g.votes[i] = (byte) (v.charAt(i) - '0');
            g.followed[i] = f.charAt(i) == '1';
        }
        readCards(m.get("deck"), g.deck);
        readCards(m.get("discard"), g.discardPile);
        readCards(m.get("hand"), g.hand);
        g.familyCards = Integer.parseInt(m.get("family"));
        g.informantCards = Integer.parseInt(m.get("informant"));
        g.refusals = Integer.parseInt(m.get("refusals"));
        g.phase = Phase.valueOf(m.get("phase"));
        g.outcome = Outcome.valueOf(m.get("outcome"));
        g.round = Integer.parseInt(m.get("round"));
        g.consigliere = Integer.parseInt(m.get("consigliere"));
        g.rotation = Integer.parseInt(m.get("rotation"));
        g.special = Integer.parseInt(m.get("special"));
        g.nominee = Integer.parseInt(m.get("nominee"));
        g.lastConsigliere = Integer.parseInt(m.get("lastConsigliere"));
        g.lastParrain = Integer.parseInt(m.get("lastParrain"));
        g.lastVotePassed = Boolean.parseBoolean(m.get("lastVotePassed"));
        g.omertaRefused = Boolean.parseBoolean(m.get("omertaRefused"));
        g.power = Power.valueOf(m.get("power"));
        String lp = m.get("lastPlaced");
        g.lastPlaced = lp == null || lp.isEmpty() ? null : Card.of(lp.charAt(0));
        g.lastPlacedByDeck = Boolean.parseBoolean(m.get("lastPlacedByDeck"));
        return g;
    }

    private static String cards(List<Card> l) {
        StringBuilder b = new StringBuilder();
        for (Card c : l) b.append(c.code());
        return b.toString();
    }

    private static void readCards(String s, List<Card> into) {
        if (s == null) return;
        for (int i = 0; i < s.length(); i++) into.add(Card.of(s.charAt(i)));
    }
}
