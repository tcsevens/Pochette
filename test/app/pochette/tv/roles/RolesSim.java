package app.pochette.tv.roles;

import app.pochette.tv.roles.Game.Outcome;
import app.pochette.tv.roles.Game.Phase;
import app.pochette.tv.roles.Rules.Card;
import app.pochette.tv.roles.Rules.Power;
import app.pochette.tv.roles.Rules.Role;

import java.util.List;
import java.util.Random;

/**
 * Plays thousands of games with simple bots to check that the engine never gets stuck and to give a first idea of
 * the balance. Real players talk and bluff, so these numbers are a sanity check, not a verdict.
 * Every few actions the game is saved and reloaded, to exercise save and resume.
 */
public final class RolesSim {

    public static void main(String[] args) {
        int games = args.length > 0 ? Integer.parseInt(args[0]) : 2000;
        System.out.println("players  family%  informants%   | 5 family  chief shot | 6 informant  chief elected | rounds");
        for (int p = Rules.MIN_PLAYERS; p <= Rules.MAX_PLAYERS; p++) {
            int[] byOutcome = new int[Outcome.values().length];
            long rounds = 0;
            for (int k = 0; k < games; k++) {
                Random rnd = new Random(p * 1_000_003L + k);
                Game g = play(p, rnd);
                byOutcome[g.outcome().ordinal()]++;
                rounds += g.round();
            }
            int fam = byOutcome[Outcome.FAMILY_CARDS.ordinal()] + byOutcome[Outcome.CHIEF_EXECUTED.ordinal()];
            System.out.printf("%5d    %5.1f    %5.1f        | %7.1f  %9.1f  | %10.1f  %13.1f  | %5.1f%n",
                    p, pct(fam, games), pct(games - fam, games),
                    pct(byOutcome[Outcome.FAMILY_CARDS.ordinal()], games),
                    pct(byOutcome[Outcome.CHIEF_EXECUTED.ordinal()], games),
                    pct(byOutcome[Outcome.INFORMANT_CARDS.ordinal()], games),
                    pct(byOutcome[Outcome.CHIEF_ELECTED.ordinal()], games),
                    rounds / (double) games);
        }
    }

    static double pct(int a, int b) { return 100.0 * a / b; }

    /** One full game. Fails loudly if it runs too long or an action is refused. */
    static Game play(int players, Random rnd) {
        Game g = Game.create(players, rnd);
        Brain brain = new Brain(g, rnd);
        int steps = 0;
        while (g.phase() != Phase.OVER) {
            if (++steps > 2000) throw new IllegalStateException("game stuck:\n" + g.save());
            step(g, brain, rnd);
            if (rnd.nextInt(7) == 0) {
                String s = g.save();
                Game back = Game.load(s, rnd);
                if (!s.equals(back.save())) throw new IllegalStateException("save/load mismatch");
                brain.game = back;
                g = back;
            }
        }
        return g;
    }

    static void step(Game g, Brain b, Random rnd) {
        int c = g.consigliere();
        switch (g.phase()) {
            case NOMINATION:
                g.nominate(b.nominate(c, g.eligibleNominees()));
                break;
            case VOTE:
                for (int i = 0; i < g.players(); i++) if (g.alive(i)) g.vote(i, b.vote(i, c, g.nominee()));
                break;
            case DISCARD:
                g.discard(b.discard(c, g.hand()));
                break;
            case ENACT: {
                int parrain = g.nominee();
                if (g.omertaAvailable() && b.wantsOmerta(parrain, g.hand())) g.askOmerta();
                else {
                    int keep = b.keep(parrain, g.hand());
                    b.afterEnact(c, parrain, g.hand().get(keep));
                    g.enact(keep);
                }
                break;
            }
            case OMERTA:
                g.answerOmerta(b.acceptOmerta(c));
                break;
            case POWER: {
                Power p = g.pendingPower();
                if (p == Power.FILATURE) {
                    List<Integer> t = g.filatureTargets();
                    int target = b.mostSuspect(c, t);
                    boolean inf = g.filature(target);
                    b.learn(c, target, inf);
                } else if (p == Power.RENSEIGNEMENT) {
                    g.peek();
                    g.renseignementDone();
                } else if (p == Power.SUCCESSION) {
                    g.succession(b.leastSuspect(c, g.otherLivingPlayers()));
                } else {
                    g.execution(b.mostSuspect(c, g.otherLivingPlayers()));
                }
                break;
            }
            default:
                throw new IllegalStateException();
        }
    }

    /**
     * Shared, simple bot logic. Family players keep a suspicion score from the cards their governments passed;
     * informants know their side and push informant cards, with a little bluff.
     */
    static final class Brain {
        Game game;
        final Random rnd;
        /** suspicion[observer][target] for family observers. */
        final double[][] suspicion;

        Brain(Game g, Random rnd) {
            this.game = g;
            this.rnd = rnd;
            suspicion = new double[g.players()][g.players()];
        }

        boolean informant(int seat) { return game.role(seat).informant(); }

        int nominate(int c, List<Integer> eligible) {
            if (informant(c)) {
                for (int s : eligible)
                    if (game.role(s) == Role.CHIEF && game.decisiveNomination() && game.allies(c).contains(s)) return s;
                for (int s : eligible) if (game.allies(c).contains(s) && rnd.nextInt(3) == 0) return s;
                return eligible.get(rnd.nextInt(eligible.size()));
            }
            return leastSuspect(c, eligible);
        }

        boolean vote(int voter, int c, int parrain) {
            if (informant(voter)) {
                if (game.decisiveNomination() && game.role(parrain) == Role.CHIEF && game.allies(voter).contains(parrain)) return true;
                boolean friends = game.allies(voter).contains(c) || game.allies(voter).contains(parrain) || voter == c || voter == parrain;
                return friends || rnd.nextInt(10) < (game.lastChance() ? 7 : 5);
            }
            if (voter == c || voter == parrain) return true;
            double s = suspicion[voter][c] + suspicion[voter][parrain] * (game.decisiveNomination() ? 2 : 1);
            if (game.lastChance()) s -= 0.6;
            return s < 0.8 + rnd.nextDouble() * 0.6;
        }

        int discard(int c, List<Card> hand) {
            Card drop = informant(c) && rnd.nextInt(10) < 8 ? Card.FAMILY : Card.INFORMANT;
            int i = hand.indexOf(drop);
            return i >= 0 ? i : 0;
        }

        int keep(int parrain, List<Card> hand) {
            Card want = informant(parrain) && rnd.nextInt(10) < 8 ? Card.INFORMANT : Card.FAMILY;
            int i = hand.indexOf(want);
            return i >= 0 ? i : 0;
        }

        boolean wantsOmerta(int parrain, List<Card> hand) {
            return !informant(parrain) && !hand.contains(Card.FAMILY);
        }

        boolean acceptOmerta(int c) { return !informant(c); }

        /** Everyone sees which government passed which card. */
        void afterEnact(int c, int parrain, Card card) {
            double d = card == Card.INFORMANT ? 0.5 : -0.25;
            for (int o = 0; o < game.players(); o++) {
                if (o != c) suspicion[o][c] += d;
                if (o != parrain) suspicion[o][parrain] += d;
            }
        }

        void learn(int observer, int target, boolean informant) {
            suspicion[observer][target] += informant ? 5 : -5;
        }

        int mostSuspect(int c, List<Integer> among) {
            if (informant(c)) {
                for (int s : among) if (!informant(s) && rnd.nextInt(2) == 0) return s;
                for (int s : among) if (!informant(s)) return s;
                return among.get(0);
            }
            int best = among.get(0);
            for (int s : among) if (suspicion[c][s] + rnd.nextDouble() * 0.3 > suspicion[c][best]) best = s;
            return best;
        }

        int leastSuspect(int c, List<Integer> among) {
            if (informant(c)) {
                for (int s : among) if (game.allies(c).contains(s)) return s;
                return among.get(rnd.nextInt(among.size()));
            }
            int best = among.get(0);
            for (int s : among) if (suspicion[c][s] + rnd.nextDouble() * 0.3 < suspicion[c][best]) best = s;
            return best;
        }
    }
}
