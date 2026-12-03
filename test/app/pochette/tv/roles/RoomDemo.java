package app.pochette.tv.roles;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Enumeration;
import java.util.Random;

/**
 * Try the phone pages on real phones before the TV screens exist. Runs the lobby server on this computer; the
 * keyboard plays the TV remote. Phones on the same Wi-Fi open the printed address (one browser per player:
 * the seat is remembered per browser).
 */
public final class RoomDemo {
    public static void main(String[] args) throws Exception {
        String page = new String(Files.readAllBytes(Paths.get("res/raw/consiglieri_phone.html")), "UTF-8");
        Room room = new Room(new Random());
        if (args.length > 0) room.setDeliberation(Integer.parseInt(args[0]), Integer.parseInt(args[0]) * 3 / 2);
        RoomServer srv = new RoomServer(room, page);
        if (!srv.start(8090)) { System.out.println("No free port between 8090 and 8109."); return; }
        System.out.println("Phones: " + srv.url(lanIp()));
        System.out.println("Keys: [Enter] = OK of the remote, s = start, r = ritual done, n = refuse a reclaim, q = quit");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String line;
        status(room);
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.equals("q")) break;
            if (line.equals("s")) System.out.println(room.start() ? "Roles dealt." : "Need 5 to 10 players.");
            else if (line.equals("r")) room.ritualDone();
            else if (line.equals("n")) room.answerClaim(false);
            else ok(room);
            status(room);
        }
        srv.stop();
    }

    /** What the OK key of the remote would do now. */
    static void ok(Room room) {
        if (room.pendingClaim() >= 0) { room.answerClaim(true); return; }
        if (room.showingReveal() || room.showingExplain() || room.showingExile() >= 0) { room.tvContinue(); return; }
        if (room.stage() == Room.Stage.RITUAL) { room.ritualDone(); return; }
        room.openVoteNow();
    }

    static void status(Room room) {
        StringBuilder b = new StringBuilder("[" + room.stage());
        Game g = room.game();
        if (g != null && room.stage() == Room.Stage.PLAY) {
            b.append(" · ").append(g.phase()).append(" · Famille ").append(g.familyCards()).append("/5 · Indics ")
             .append(g.informantCards()).append("/6 · refus ").append(g.refusals());
            if (g.phase() == Game.Phase.OVER) b.append(" · ").append(g.outcome());
        }
        b.append("] ");
        for (int i = 0; i < room.seats(); i++) b.append(room.name(i)).append(room.connected(i) ? "" : "(off)").append(' ');
        if (room.pendingClaim() >= 0) b.append("· RECLAIM for ").append(room.name(room.pendingClaim())).append(": Enter = accept, n = refuse");
        if (room.showingReveal()) b.append("· votes shown: Enter to continue");
        if (room.showingExplain()) b.append("· card shown: Enter to continue");
        if (room.showingExile() >= 0) b.append("· ").append(room.name(room.showingExile())).append(" left for Miami: Enter");
        if (room.stage() == Room.Stage.RITUAL) b.append("· ritual: Enter when done");
        System.out.println(b);
    }

    static String lanIp() throws Exception {
        for (Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces(); e.hasMoreElements(); ) {
            NetworkInterface ni = e.nextElement();
            if (!ni.isUp() || ni.isLoopback()) continue;
            for (Enumeration<InetAddress> a = ni.getInetAddresses(); a.hasMoreElements(); ) {
                InetAddress x = a.nextElement();
                if (x instanceof Inet4Address && x.isSiteLocalAddress()) return x.getHostAddress();
            }
        }
        return "127.0.0.1";
    }
}
