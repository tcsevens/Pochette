package app.pochette.tv.roles;

import java.util.Random;

/** Tables of fictitious players play whole games, the test only plays the TV remote (OK). */
public final class BotsTest {
    public static void main(String[] args) {
        Room.BOT_THINK_MS = 0;
        int games = 0, over = 0;
        for (int n = Rules.MIN_PLAYERS; n <= Rules.MAX_PLAYERS; n++) {
            for (int k = 0; k < 30; k++) {
                Random r = new Random(n * 1000 + k);
                Room room = new Room(r);
                room.setDeliberation(0, 0);
                for (int i = 0; i < n; i++) if (!room.addBot()) throw new AssertionError("addBot " + i);
                if (room.addBot() && n == Rules.MAX_PLAYERS) throw new AssertionError("11th bot accepted");
                if (!room.start()) throw new AssertionError("start " + n);
                // save/load in the middle keeps the bots
                for (int step = 0; step < 5000; step++) {
                    if (step == 40) room = Room.load(room.save(), r);
                    if (room.stage() == Room.Stage.RITUAL) room.ritualDone();
                    if (room.stage() == Room.Stage.PLAY && room.game().phase() == Game.Phase.OVER) break;
                    if (!room.botStep(r)) room.tvContinue();   // nothing for the bots: the host presses OK
                }
                games++;
                if (room.stage() == Room.Stage.PLAY && room.game().phase() == Game.Phase.OVER) over++;
                else throw new AssertionError("game " + n + "/" + k + " stuck in " + room.stage() + " " + (room.game() == null ? "" : room.game().phase()));
                for (int i = 0; i < n; i++) if (!room.isBot(i)) throw new AssertionError("bot flag lost");
            }
        }
        System.out.println("OK " + over + "/" + games + " games of fictitious players to the end");
    }
}
