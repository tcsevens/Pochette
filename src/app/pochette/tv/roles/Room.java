package app.pochette.tv.roles;

import app.pochette.tv.roles.Game.Phase;
import app.pochette.tv.roles.Rules.Card;
import app.pochette.tv.roles.Rules.Power;
import app.pochette.tv.roles.Rules.Role;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The table around the engine: seats, names, phone tokens, connection, and the pacing that turns the rules into a
 * talking game (cards to look at, the eyes-closed ritual, deliberation before votes, announce-then-confirm for
 * decisive choices, TV reveals). Phones act through {@link RoomServer}; the TV calls the host methods.
 * Pure Java and thread-safe: every public method is synchronized.
 */
public final class Room {

    /** Big steps of an evening. */
    public enum Stage { LOBBY, CARDS, RITUAL, PLAY }

    /** What a pending two-step choice is about. */
    public enum Intent { NONE, NOMINATE, SUCCESSION, EXECUTION }

    public static final int NAME_MAX = 12;
    static final long CONNECTED_MS = 5000;

    static final class Seat {
        String name;
        String token;
        long lastSeen;
        boolean sawCard;
        /** Fictitious player (to try the game alone): plays by itself, see {@link #botStep}. */
        boolean bot;
    }

    static final class Claim {
        final String id;
        final int seat;
        int status; // 0 waiting, 1 accepted, 2 refused
        String token;
        Claim(String id, int seat) { this.id = id; this.seat = seat; }
    }

    private final Random rnd;
    private final SecureRandom secure = new SecureRandom();
    private final List<Seat> seats = new ArrayList<>();
    private Stage stage = Stage.LOBBY;
    private Game game;

    /** Deliberation before a vote, in seconds (0: none). The last-chance vote uses its own length. */
    private int deliberation = 60, lastChanceDeliberation = 90;

    // pacing of the current round
    private Intent intent = Intent.NONE;
    /** When the pending choice was announced (fictitious players let the table talk before confirming). */
    private long intentAt;
    static long BOT_THINK_MS = 9000;   // tests set it to 0
    private int intentSeat = -1;
    private long voteOpensAt;
    /** Start of the current deliberation (0: none, e.g. a decisive Parrain already discussed). */
    private long deliberationAt;
    private boolean reveal, explain, explainByDeck;
    private int exiled = -1;
    private byte[] shownVotes;
    private boolean shownPassed;
    private int shownConsigliere = -1, shownNominee = -1;
    private Card shownCard;
    private boolean pendingDeckExplain;
    /** Secret answer of a Filature, kept for the Consigliere until they close it. */
    private int followSeat = -1, followedTarget = -1;
    private boolean followedInformant;

    private Claim claim;

    public Room(Random rnd) { this.rnd = rnd; }

    // ------------------------------------------------------------------ lobby

    /** A phone takes a seat before the game. Returns its token, or null (full, started, bad or taken name). */
    public synchronized String join(String rawName) {
        if (stage != Stage.LOBBY || seats.size() >= Rules.MAX_PLAYERS) return null;
        String name = cleanName(rawName);
        if (name.isEmpty()) return null;
        for (Seat s : seats) if (s.name.equalsIgnoreCase(name)) return null;
        Seat s = new Seat();
        s.name = name;
        s.token = newToken();
        s.lastSeen = now();
        seats.add(s);
        return s.token;
    }

    static String cleanName(String raw) {
        if (raw == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : raw.trim().toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '\'') b.append(c);
            if (b.length() >= NAME_MAX) break;
        }
        return b.toString().trim();
    }

    private static final String[] BOT_NAMES = {"Bruno", "Carla", "Dario", "Elena", "Fabio", "Gina", "Lino", "Marta", "Nico", "Paola"};

    /** Adds a fictitious player in the lobby (testing alone or with few phones). False when the table is full. */
    public synchronized boolean addBot() {
        for (String n : BOT_NAMES) {
            if (join(n) != null) { seats.get(seats.size() - 1).bot = true; return true; }
        }
        return false;
    }

    public synchronized boolean isBot(int seat) { return seats.get(seat).bot; }

    /**
     * One move of one fictitious player, if one has something to do. Call it every second or so: bots act one at a
     * time, like a slow table. They never press the remote (OK stays with the host).
     */
    public synchronized boolean botStep(Random r) {
        long t = now();
        boolean any = false;
        for (Seat x : seats) if (x.bot) { x.lastSeen = t; any = true; }
        if (!any) return false;
        if (stage == Stage.CARDS) {
            for (int i = 0; i < seats.size(); i++) if (seats.get(i).bot && !seats.get(i).sawCard) return act(i, "seen", 0);
            return false;
        }
        if (stage != Stage.PLAY || game.phase() == Phase.OVER) return false;
        if (followSeat >= 0 && seats.get(followSeat).bot) return act(followSeat, "closeResult", 0);
        if (blocked()) return false;
        int c = game.consigliere();
        boolean cb = seats.get(c).bot;
        if (intent != Intent.NONE) return cb && t - intentAt >= BOT_THINK_MS && act(c, "confirm", 0);
        switch (game.phase()) {
            case NOMINATION:
                return cb && act(c, "choose", pick(game.eligibleNominees(), r));
            case VOTE:
                if (!voteOpen()) return false;
                for (int i = 0; i < seats.size(); i++)
                    if (seats.get(i).bot && game.alive(i) && game.vote(i) == 0) return act(i, "vote", r.nextInt(10) < 7 ? 1 : 0);
                return false;
            case DISCARD:
                return cb && act(c, "discard", r.nextInt(game.hand().size()));
            case ENACT:
                int nom = game.nominee();
                return seats.get(nom).bot && act(nom, "enact", r.nextInt(game.hand().size()));
            case OMERTA:
                return cb && act(c, "omertaAnswer", r.nextBoolean() ? 1 : 0);
            case POWER:
                if (!cb) return false;
                switch (game.pendingPower()) {
                    case FILATURE: return act(c, "follow", pick(game.filatureTargets(), r));
                    case RENSEIGNEMENT: return act(c, "peekDone", 0);
                    default: return act(c, "choose", pick(game.otherLivingPlayers(), r));
                }
            default:
                return false;
        }
    }

    private static int pick(List<Integer> l, Random r) { return l.isEmpty() ? -1 : l.get(r.nextInt(l.size())); }

    /** Host removes a seat in the lobby (someone left). */
    public synchronized void kick(int seat) {
        if (stage == Stage.LOBBY && seat >= 0 && seat < seats.size()) seats.remove(seat);
    }

    public synchronized boolean canStart() {
        return stage == Stage.LOBBY && seats.size() >= Rules.MIN_PLAYERS;
    }

    /** Host deals the roles. Phones then show their card face down. */
    public synchronized boolean start() {
        if (!canStart()) return false;
        game = Game.create(seats.size(), rnd);
        stage = Stage.CARDS;
        resetPacing();
        return true;
    }

    public synchronized void setDeliberation(int seconds, int lastChanceSeconds) {
        deliberation = Math.max(WAIT_FOR_HOST, seconds);
        lastChanceDeliberation = Math.max(WAIT_FOR_HOST, lastChanceSeconds);
    }

    // ------------------------------------------------------------------ reading (TV)

    public synchronized Stage stage() { return stage; }
    public synchronized Game game() { return game; }
    public synchronized int seats() { return seats.size(); }
    public synchronized String name(int seat) { return seats.get(seat).name; }
    public synchronized boolean connected(int seat) { return now() - seats.get(seat).lastSeen < CONNECTED_MS; }
    public synchronized boolean sawCard(int seat) { return seats.get(seat).sawCard; }
    public synchronized int cardsSeen() {
        int c = 0;
        for (Seat s : seats) if (s.sawCard) c++;
        return c;
    }
    public synchronized Intent intent() { return intent; }
    public synchronized int intentSeat() { return intentSeat; }
    /** Deliberation length meaning "no timer": the vote opens when the host presses OK. */
    public static final int WAIT_FOR_HOST = -1;

    /** Seconds before the vote opens on the phones (0: open, -1: waits for the host's OK). */
    public synchronized int voteOpensIn() {
        if (voteOpensAt == Long.MAX_VALUE) return -1;
        return (int) Math.max(0, (voteOpensAt - now() + 999) / 1000);
    }
    public synchronized boolean voteOpen() { return game != null && game.phase() == Phase.VOTE && voteOpensAt <= now() && !blocked(); }
    public synchronized boolean showingReveal() { return reveal; }
    /** Milliseconds since the deliberation before this vote began, or -1 (no vote, or no deliberation). */
    public synchronized long deliberationMs() {
        if (game == null || game.phase() != Phase.VOTE || deliberationAt == 0) return -1;
        return now() - deliberationAt;
    }
    public synchronized boolean showingExplain() { return explain; }
    public synchronized boolean explainByDeck() { return explainByDeck; }
    public synchronized Card shownCard() { return shownCard; }
    public synchronized int showingExile() { return exiled; }
    public synchronized boolean shownPassed() { return shownPassed; }
    public synchronized int shownVote(int seat) { return shownVotes == null ? 0 : shownVotes[seat]; }
    public synchronized int shownConsigliere() { return shownConsigliere; }
    public synchronized int shownNominee() { return shownNominee; }
    /** Seat asking to be taken back, or -1. */
    public synchronized int pendingClaim() { return claim != null && claim.status == 0 ? claim.seat : -1; }

    // ------------------------------------------------------------------ host actions (TV remote)

    /** Ritual over (the TV played it): the game starts. */
    public synchronized void ritualDone() {
        if (stage == Stage.RITUAL) stage = Stage.PLAY;
    }

    /** OK during deliberation: everyone is ready, the vote opens now. */
    public synchronized void openVoteNow() { voteOpensAt = 0; }

    /** OK after the vote reveal, the card explanation or the exile screen. */
    public synchronized void tvContinue() {
        if (reveal) {
            reveal = false;
            if (pendingDeckExplain) {
                pendingDeckExplain = false;
                explain = true;
                explainByDeck = true;
                shownCard = game.lastPlaced();
            }
            return;
        }
        if (explain) { explain = false; explainByDeck = false; return; }
        if (exiled >= 0) exiled = -1;
    }

    /** OK or RETOUR on a reclaim request. */
    public synchronized void answerClaim(boolean accept) {
        if (claim == null || claim.status != 0) return;
        if (!accept) { claim.status = 2; return; }
        Seat s = seats.get(claim.seat);
        s.token = newToken();
        s.lastSeen = now();
        claim.token = s.token;
        claim.status = 1;
    }

    // ------------------------------------------------------------------ reclaim (phone without a token)

    /** Starts a request to take back {@code seat}; returns its id, or null. One request at a time. */
    public synchronized String claim(int seat) {
        if (stage == Stage.LOBBY || seat < 0 || seat >= seats.size()) return null;
        if (claim != null && claim.status == 0) return null;
        claim = new Claim(newToken(), seat);
        return claim.id;
    }

    /** Status of a request: "wait", "no", or "ok:" followed by the new token. */
    public synchronized String claimStatus(String id) {
        if (claim == null || !claim.id.equals(id)) return "no";
        if (claim.status == 0) return "wait";
        if (claim.status == 2) return "no";
        return "ok:" + claim.token;
    }

    public synchronized void cancelClaim(String id) {
        if (claim != null && claim.id.equals(id) && claim.status == 0) claim = null;
    }

    // ------------------------------------------------------------------ phone actions

    /** Seat of a token, or -1. Marks the phone as connected. */
    public synchronized int seatOf(String token) {
        if (token == null) return -1;
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).token.equals(token)) {
                seats.get(i).lastSeen = now();
                return i;
            }
        }
        return -1;
    }

    /**
     * One action from the phone of {@code seat}. Returns false when the action does not fit the moment
     * (the phone then just refreshes).
     */
    public synchronized boolean act(int seat, String action, int value) {
        try {
            return doAct(seat, action, value);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean doAct(int seat, String a, int v) {
        if ("seen".equals(a)) {
            if (stage != Stage.CARDS) return false;
            seats.get(seat).sawCard = true;
            if (cardsSeen() == seats.size()) stage = Stage.RITUAL;
            return true;
        }
        if (stage != Stage.PLAY || game.phase() == Phase.OVER || blocked()) return false;
        int c = game.consigliere();
        switch (a) {
            case "choose": // nomination, Succession or Exécution target
                if (seat != c) return false;
                return choose(v);
            case "confirm":
                if (seat != c || intent == Intent.NONE) return false;
                return confirm();
            case "vote":
                if (!voteOpen() || !game.alive(seat)) return false;
                int nom = game.nominee(), placedBefore = placedTotal();
                if (game.vote(seat, v == 1)) afterVote(c, nom, placedBefore);
                return true;
            case "discard":
                if (seat != c || game.phase() != Phase.DISCARD) return false;
                game.discard(v);
                return true;
            case "enact":
                if (seat != game.nominee() || game.phase() != Phase.ENACT) return false;
                game.enact(v);
                afterPlacement(false);
                return true;
            case "omerta":
                if (seat != game.nominee()) return false;
                game.askOmerta();
                return true;
            case "omertaAnswer":
                if (seat != c || game.phase() != Phase.OMERTA) return false;
                int placed = placedTotal();
                game.answerOmerta(v == 1);
                if (v == 1 && placedTotal() > placed) { explain = true; explainByDeck = true; shownCard = game.lastPlaced(); }
                return true;
            case "follow":
                if (seat != c || game.pendingPower() != Power.FILATURE) return false;
                followedInformant = game.filature(v);
                followSeat = seat;
                followedTarget = v;
                return true;
            case "closeResult":
                if (seat != followSeat) return false;
                followSeat = followedTarget = -1;
                return true;
            case "peekDone":
                if (seat != c || game.pendingPower() != Power.RENSEIGNEMENT) return false;
                game.renseignementDone();
                return true;
            default:
                return false;
        }
    }

    /** Nomination or power target. Decisive choices are only announced; the others take effect at once. */
    private boolean choose(int target) {
        Phase p = game.phase();
        if (p == Phase.NOMINATION) {
            if (!game.eligibleNominees().contains(target)) return false;
            if (game.decisiveNomination()) { announce(Intent.NOMINATE, target); return true; }
            game.nominate(target);
            startDeliberation();
            return true;
        }
        Power pw = game.pendingPower();
        if (pw == Power.SUCCESSION) {
            if (!game.otherLivingPlayers().contains(target)) return false;
            if (game.informantCards() >= Rules.CHIEF_DANGER) { announce(Intent.SUCCESSION, target); return true; }
            game.succession(target);
            return true;
        }
        if (pw == Power.EXECUTION) {
            if (!game.otherLivingPlayers().contains(target)) return false;
            announce(Intent.EXECUTION, target);
            return true;
        }
        return false;
    }

    private void announce(Intent i, int target) {
        intent = i;
        intentSeat = target;
        intentAt = now();
    }

    private boolean confirm() {
        int target = intentSeat;
        Intent i = intent;
        intent = Intent.NONE;
        intentSeat = -1;
        if (i == Intent.NOMINATE) {
            game.nominate(target);
            voteOpensAt = 0; // the table already talked
            deliberationAt = 0;
        } else if (i == Intent.SUCCESSION) {
            game.succession(target);
        } else if (i == Intent.EXECUTION) {
            game.execution(target);
            exiled = target;
        }
        return true;
    }

    private void startDeliberation() {
        deliberationAt = now();
        int sec = game.lastChance() ? lastChanceDeliberation : deliberation;
        voteOpensAt = sec < 0 ? Long.MAX_VALUE : sec == 0 ? 0 : now() + sec * 1000L;
    }

    private int placedTotal() { return game.familyCards() + game.informantCards(); }

    private void afterVote(int consigliere, int nominee, int placedBefore) {
        reveal = true;
        shownVotes = new byte[game.players()];
        for (int i = 0; i < game.players(); i++) shownVotes[i] = (byte) game.vote(i);
        shownPassed = game.lastVotePassed();
        shownConsigliere = consigliere;
        shownNominee = nominee;
        pendingDeckExplain = !shownPassed && placedTotal() > placedBefore;
        voteOpensAt = 0;
    }

    private void afterPlacement(boolean byDeck) {
        explain = true;
        explainByDeck = byDeck;
        shownCard = game.lastPlaced();
    }

    /** True while the TV shows something everyone must look at. */
    private boolean blocked() { return reveal || explain || exiled >= 0 || pendingClaim() >= 0; }

    private void resetPacing() {
        intent = Intent.NONE;
        intentSeat = -1;
        voteOpensAt = 0;
        reveal = explain = explainByDeck = pendingDeckExplain = false;
        exiled = -1;
        followSeat = followedTarget = -1;
    }

    // ------------------------------------------------------------------ phone view

    /** JSON for the phone of {@code seat}: what to show and what it may do. */
    public synchronized String state(int seat) {
        Json j = new Json();
        Seat me = seats.get(seat);
        j.str("stage", stage.name()).num("seat", seat).str("name", me.name);
        j.raw("players", playersJson());
        if (stage == Stage.LOBBY) {
            j.str("screen", "lobby").bool("canStart", canStart());
            return j.end();
        }
        Role r = game.role(seat);
        j.str("role", r.name());
        // No ally names on the phones, ever: the informants find each other only during the eyes-closed ritual.
        j.bool("chiefBlind", Rules.chiefBlind(game.players()));
        if (stage == Stage.CARDS) {
            j.str("screen", me.sawCard ? "waitCards" : "card").num("seen", cardsSeen());
            return j.end();
        }
        if (stage == Stage.RITUAL) return j.str("screen", "dark").end();

        j.num("family", game.familyCards()).num("informant", game.informantCards()).num("refusals", game.refusals());
        j.num("consigliere", game.consigliere()).num("nominee", game.nominee());
        j.bool("alive", game.alive(seat));
        if (game.phase() == Phase.OVER) {
            j.str("screen", "over").str("outcome", game.outcome().name());
            StringBuilder roles = new StringBuilder("[");
            for (int i = 0; i < game.players(); i++) roles.append(i > 0 ? "," : "").append('"').append(game.role(i).name()).append('"');
            return j.raw("roles", roles.append(']').toString()).end();
        }
        if (!game.alive(seat)) return j.str("screen", "exiled").end();
        if (followSeat == seat) {
            return j.str("screen", "followResult").num("target", followedTarget).bool("informantSide", followedInformant).end();
        }
        if (blocked()) return j.str("screen", "watch").str("why", reveal ? "reveal" : explain ? "explain" : exiled >= 0 ? "exile" : "claim").end();

        int c = game.consigliere();
        switch (game.phase()) {
            case NOMINATION:
                if (seat != c) return j.str("screen", "watch").str("why", intent == Intent.NOMINATE ? "intent" : "nominating").end();
                if (intent == Intent.NOMINATE) return j.str("screen", "confirm").str("kind", "NOMINATE").num("target", intentSeat).raw("choices", list(game.eligibleNominees())).end();
                return j.str("screen", "nominate").raw("choices", list(game.eligibleNominees())).bool("decisive", game.decisiveNomination()).end();
            case VOTE:
                j.num("opensIn", voteOpensIn()).num("myVote", game.vote(seat)).bool("lastChance", game.lastChance());
                return j.str("screen", "vote").end();
            case DISCARD:
                if (seat != c) return j.str("screen", "watch").str("why", "deciding").end();
                return j.str("screen", "discard").raw("hand", cards(game.hand())).end();
            case ENACT:
                if (seat != game.nominee()) return j.str("screen", "watch").str("why", "deciding").end();
                return j.str("screen", "enact").raw("hand", cards(game.hand())).bool("omerta", game.omertaAvailable()).end();
            case OMERTA:
                if (seat == c) return j.str("screen", "omertaAnswer").raw("hand", cards(game.hand())).end();
                return j.str("screen", "watch").str("why", "omerta").end();
            case POWER: {
                Power pw = game.pendingPower();
                if (seat != c) return j.str("screen", "watch").str("why", intent != Intent.NONE ? "intent" : "power").str("power", pw.name()).end();
                j.str("power", pw.name());
                if (pw == Power.FILATURE) return j.str("screen", "power").raw("choices", list(game.filatureTargets())).end();
                if (pw == Power.RENSEIGNEMENT) return j.str("screen", "peek").raw("hand", cards(game.peek())).end();
                if (intent != Intent.NONE) return j.str("screen", "confirm").str("kind", intent.name()).num("target", intentSeat).raw("choices", list(game.otherLivingPlayers())).end();
                return j.str("screen", "power").raw("choices", list(game.otherLivingPlayers())).end();
            }
            default:
                return j.str("screen", "watch").str("why", "wait").end();
        }
    }

    /** Names and connection, for the reclaim list and the phones. */
    public synchronized String playersJson() {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < seats.size(); i++) {
            Seat s = seats.get(i);
            if (i > 0) b.append(',');
            b.append("{\"name\":\"").append(Json.esc(s.name)).append("\",\"on\":").append(now() - s.lastSeen < CONNECTED_MS).append('}');
        }
        return b.append(']').toString();
    }

    private static String list(List<Integer> l) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) b.append(i > 0 ? "," : "").append(l.get(i));
        return b.append(']').toString();
    }

    private static String cards(List<Card> l) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) b.append(i > 0 ? "," : "").append('"').append(l.get(i).code()).append('"');
        return b.append(']').toString();
    }

    // ------------------------------------------------------------------ save and resume

    /** Seats, tokens, stage and the engine. On resume, pacing restarts cleanly (no half-shown reveal). */
    public synchronized String save() {
        StringBuilder b = new StringBuilder("room=1\n");
        b.append("stage=").append(stage.name()).append('\n');
        b.append("delib=").append(deliberation).append(',').append(lastChanceDeliberation).append('\n');
        for (Seat s : seats) b.append("seat=").append(s.token).append('|').append(s.sawCard ? "1" : "0").append(s.bot ? "b" : "").append('|').append(s.name).append('\n');
        if (game != null) b.append("--game--\n").append(game.save());
        return b.toString();
    }

    public static Room load(String text, Random rnd) {
        Room r = new Room(rnd);
        int g = text.indexOf("--game--\n");
        String head = g < 0 ? text : text.substring(0, g);
        for (String line : head.split("\n")) {
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String k = line.substring(0, eq), v = line.substring(eq + 1);
            if (k.equals("stage")) r.stage = Stage.valueOf(v);
            else if (k.equals("delib")) {
                String[] d = v.split(",");
                r.deliberation = Integer.parseInt(d[0]);
                r.lastChanceDeliberation = Integer.parseInt(d[1]);
            } else if (k.equals("seat")) {
                String[] p = v.split("\\|", 3);
                Seat s = new Seat();
                s.token = p[0];
                s.sawCard = p[1].startsWith("1");
                s.bot = p[1].endsWith("b");
                s.name = p[2];
                r.seats.add(s);
            }
        }
        if (g >= 0) r.game = Game.load(text.substring(g + 9), rnd);
        if (r.stage == Stage.PLAY && r.game.phase() == Phase.VOTE) r.startDeliberation();
        return r;
    }

    // ------------------------------------------------------------------ helpers

    private String newToken() {
        long v = secure.nextLong() & Long.MAX_VALUE;
        return Long.toString(v, 36);
    }

    long now() { return System.currentTimeMillis(); }

    /** Tiny JSON object builder. */
    static final class Json {
        private final StringBuilder b = new StringBuilder("{");

        Json key(String k) {
            if (b.length() > 1) b.append(',');
            b.append('"').append(k).append("\":");
            return this;
        }
        Json str(String k, String v) { key(k).b.append('"').append(esc(v)).append('"'); return this; }
        Json num(String k, long v) { key(k).b.append(v); return this; }
        Json bool(String k, boolean v) { key(k).b.append(v); return this; }
        Json raw(String k, String json) { key(k).b.append(json); return this; }
        String end() { return b.append('}').toString(); }

        static String esc(String s) {
            StringBuilder o = new StringBuilder();
            for (char c : s.toCharArray()) {
                if (c == '"' || c == '\\') o.append('\\').append(c);
                else if (c == '<') o.append("\\u003c");
                else if (c < 32) o.append(' ');
                else o.append(c);
            }
            return o.toString();
        }
    }
}
