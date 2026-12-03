package app.pochette.tv.roles;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lobby server end to end over real HTTP: fake phones join, look at their card, play whole games, lose their
 * page and take their seat back. The TV side is driven through the Room host methods.
 */
public final class RoomTest {
    static int passed;
    static String base;

    public static void main(String[] args) throws Exception {
        String page = new String(Files.readAllBytes(Paths.get("res/raw/consiglieri_phone.html")), "UTF-8");

        // ---- lobby rules
        Room room = new Room(new Random(7));
        RoomServer srv = new RoomServer(room, page);
        check(srv.start(8095), "server starts");
        base = "http://127.0.0.1:" + srv.port();
        check(http("GET", "/", null).contains("Les Consiglieri"), "phone page served");
        check(http("GET", "/who", null).contains("\"stage\":\"LOBBY\""), "who: lobby");
        String[] names = {"Marc", "Julie", "Sam", "Léa", "Tom", "Nora"};
        String[] tok = new String[6];
        for (int i = 0; i < 4; i++) tok[i] = http("POST", "/join", names[i]);
        check(!room.start(), "cannot start with 4");
        eq("no", http("POST", "/join", "marc"), "duplicate name refused");
        eq("no", http("POST", "/join", "   "), "empty name refused");
        for (int i = 4; i < 6; i++) tok[i] = http("POST", "/join", names[i]);
        check(http("GET", "/s?t=" + tok[0], null).contains("\"screen\":\"lobby\""), "lobby screen");
        eq("\"no\"", http("GET", "/s?t=nope", null), "unknown token");

        // ---- cards and ritual
        room.setDeliberation(0, 0);
        check(room.start(), "start with 6");
        eq("no", http("POST", "/join", "Late"), "no join after start");
        check(state(tok[0]).contains("\"screen\":\"card\""), "card face down");
        for (int i = 0; i < 6; i++) eq("ok", act(tok[i], "seen", -1), "seen " + i);
        eq(Room.Stage.RITUAL, room.stage(), "ritual after all cards seen");
        check(state(tok[3]).contains("\"screen\":\"dark\""), "phones dark during ritual");
        room.ritualDone();

        // ---- deliberation locks the vote
        room.setDeliberation(1, 1);
        int c = room.game().consigliere();
        int target = room.game().eligibleNominees().get(0);
        eq("no", act(tok[(c + 1) % 6], "choose", target), "only the Consigliere proposes");
        eq("ok", act(tok[c], "choose", target), "Consigliere proposes");
        check(state(tok[0]).contains("\"screen\":\"vote\""), "vote screen");
        eq("no", act(tok[0], "vote", 1), "vote locked while the table talks");
        Thread.sleep(1100);
        eq("ok", act(tok[0], "vote", 1), "vote open after the cigar");
        room.setDeliberation(0, 0);

        // ---- reclaim: Sam loses his page
        for (int i = 1; i < 6; i++) act(tok[i], "vote", 1);
        if (room.showingReveal()) room.tvContinue();
        check(http("GET", "/who", null).contains("\"stage\":\"PLAY\""), "who: game started");
        String id = http("POST", "/claim?s=2", null);
        check(!"no".equals(id), "claim opened");
        eq(2, room.pendingClaim(), "TV sees the request");
        eq("no", http("POST", "/claim?s=3", null), "one request at a time");
        check(state(tok[0]).contains("\"why\":\"claim\""), "game paused during the request");
        eq("wait", http("GET", "/claim?c=" + id, null), "waiting for the TV");
        room.answerClaim(false);
        eq("no", http("GET", "/claim?c=" + id, null), "TV refused");
        check(state(tok[2]).contains("\"screen\""), "old token still valid after refusal");
        id = http("POST", "/claim?s=2", null);
        room.answerClaim(true);
        String st = http("GET", "/claim?c=" + id, null);
        check(st.startsWith("ok:"), "TV accepted");
        String fresh = st.substring(3);
        eq("\"no\"", state(tok[2]), "old phone disconnected");
        tok[2] = fresh;
        check(state(tok[2]).contains("\"name\":\"Sam\""), "Sam is back");

        // ---- save, stop, resume on the same port
        String saved = room.save();
        int port = srv.port();
        srv.stop();
        Room back = Room.load(saved, new Random(9));
        RoomServer srv2 = new RoomServer(back, page);
        check(srv2.start(port), "server restarts");
        eq(port, srv2.port(), "same port after resume");
        check(state(tok[4]).contains("\"name\":\"Tom\""), "tokens survive a resume");

        // ---- play to the end over HTTP
        play(back, tok);
        check(back.game().phase() == Game.Phase.OVER, "game over");
        check(state(tok[0]).contains("\"screen\":\"over\""), "end screen on phones");
        srv2.stop();

        // ---- many full games, 5 to 10 players
        int games = 0;
        for (int p = 5; p <= 10; p++) {
            for (int k = 0; k < 15; k++) {
                Room r = new Room(new Random(p * 100 + k));
                RoomServer s = new RoomServer(r, page);
                s.start(8100);
                base = "http://127.0.0.1:" + s.port();
                r.setDeliberation(0, 0);
                String[] t = new String[p];
                for (int i = 0; i < p; i++) t[i] = http("POST", "/join", "P" + i);
                r.start();
                for (int i = 0; i < p; i++) act(t[i], "seen", -1);
                r.ritualDone();
                play(r, t);
                check(r.game().phase() == Game.Phase.OVER, "full game " + p + "/" + k);
                s.stop();
                games++;
            }
        }
        System.out.println("OK " + passed + " checks, " + games + " full games over HTTP");
    }

    /** Plays until the end like a table of polite robots, reading every screen from the phones. */
    static void play(Room room, String[] tok) throws Exception {
        Pattern screen = Pattern.compile("\"screen\":\"(\\w+)\""), choices = Pattern.compile("\"choices\":\\[(\\d+)"),
                target = Pattern.compile("\"target\":(\\d+)");
        Random rnd = new Random(tok.length);
        for (int step = 0; step < 4000 && room.game().phase() != Game.Phase.OVER; step++) {
            if (room.pendingClaim() >= 0) room.answerClaim(false);
            if (room.showingReveal() || room.showingExplain() || room.showingExile() >= 0) { room.tvContinue(); continue; }
            for (int i = 0; i < tok.length; i++) {
                String s = state(tok[i]);
                Matcher m = screen.matcher(s);
                if (!m.find()) continue;
                String sc = m.group(1);
                Matcher ch = choices.matcher(s);
                int first = ch.find() ? Integer.parseInt(ch.group(1)) : -1;
                switch (sc) {
                    case "nominate": case "power": act(tok[i], s.contains("FILATURE") ? "follow" : "choose", first); break;
                    case "confirm": act(tok[i], "confirm", -1); break;
                    case "vote": if (!s.contains("\"myVote\":1") && !s.contains("\"myVote\":2")) act(tok[i], "vote", rnd.nextInt(4) == 0 ? 0 : 1); break;
                    case "discard": act(tok[i], "discard", rnd.nextInt(3)); break;
                    case "enact": if (s.contains("\"omerta\":true") && rnd.nextBoolean()) act(tok[i], "omerta", -1); else act(tok[i], "enact", rnd.nextInt(2)); break;
                    case "omertaAnswer": act(tok[i], "omertaAnswer", rnd.nextInt(2)); break;
                    case "peek": act(tok[i], "peekDone", -1); break;
                    case "followResult": { Matcher t = target.matcher(s); check(t.find(), "follow result names a target"); act(tok[i], "closeResult", -1); break; }
                    default: break;
                }
            }
        }
    }

    static String state(String token) throws Exception { return http("GET", "/s?t=" + token, null); }

    static String act(String token, String a, int v) throws Exception {
        return http("POST", "/a?t=" + token + "&a=" + a + "&v=" + v, null);
    }

    static String http(String method, String path, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        if (body != null || "POST".equals(method)) {
            c.setDoOutput(true);
            OutputStream o = c.getOutputStream();
            o.write((body == null ? "" : body).getBytes("UTF-8"));
            o.close();
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    static void check(boolean ok, String what) {
        if (!ok) {
            System.out.println("FAIL: " + what);
            System.exit(1);
        }
        passed++;
    }

    static void eq(Object expected, Object actual, String what) {
        check(expected.equals(actual), what + " (expected " + expected + ", got " + actual + ")");
    }
}
