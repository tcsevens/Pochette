package app.pochette.tv.roles;

import app.pochette.tv.roles.Game.Outcome;
import app.pochette.tv.roles.Game.Phase;
import app.pochette.tv.roles.Rules.Card;
import app.pochette.tv.roles.Rules.Power;
import app.pochette.tv.roles.Rules.Role;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Rule checks on forced situations. Run with test/roles.sh; exits with 1 on the first failure. */
public final class RolesTest {
    private static int passed;

    public static void main(String[] args) {
        rolesPerTable();
        knowledge();
        powerTables();
        termLimits();
        smallTableTermLimits();
        voteMajorityAndTie();
        threeRefusalsLetTheDeckDecide();
        chiefElectedAfterThree();
        chiefElectedBeforeThreeIsHarmless();
        familyWinsOnFiveCards();
        informantsWinOnSixCards();
        executionOfChief();
        executionOfOther();
        filatureOncePerPlayer();
        renseignementShowsTopThree();
        successionThenRotationResumes();
        omertaAcceptedAndRefused();
        reshuffle();
        saveLoadRoundTrip();
        System.out.println("OK " + passed + " checks");
    }

    // ---------------------------------------------------------------- helpers

    /** Game with chosen roles (F, I or C per seat), deck (top first) and Consigliere 0. */
    static Game forced(String roles, String deck) {
        Game g = new Game(roles.length(), new Random(1));
        for (int i = 0; i < g.n; i++) {
            char c = roles.charAt(i);
            g.roles[i] = c == 'F' ? Role.FAMILY : c == 'I' ? Role.INFORMANT : Role.CHIEF;
            g.alive[i] = true;
        }
        for (char c : deck.toCharArray()) g.deck.add(Card.of(c));
        g.consigliere = g.rotation = 0;
        return g;
    }

    /** Elects {@code parrain} with everyone voting yes. */
    static void elect(Game g, int parrain) {
        g.nominate(parrain);
        for (int i = 0; i < g.n; i++) if (g.alive(i)) g.vote(i, true);
    }

    /** Elects and enacts: discards a card of the other kind if possible, keeps {@code want}. */
    static void pass(Game g, int parrain, Card want) {
        elect(g, parrain);
        check(g.phase() == Phase.DISCARD, "discard phase after election");
        List<Card> h = g.hand();
        int drop = h.indexOf(want == Card.FAMILY ? Card.INFORMANT : Card.FAMILY);
        g.discard(drop < 0 ? 0 : drop);
        int keep = g.hand().indexOf(want);
        check(keep >= 0, "wanted card in hand");
        g.enact(keep);
    }

    static void refuseRound(Game g) {
        g.nominate(g.eligibleNominees().get(0));
        for (int i = 0; i < g.n; i++) if (g.alive(i)) g.vote(i, false);
    }

    static void check(boolean ok, String what) {
        if (!ok) {
            System.out.println("FAIL: " + what);
            System.exit(1);
        }
        passed++;
    }

    static <T> void eq(T expected, T actual, String what) {
        check(expected == null ? actual == null : expected.equals(actual), what + " (expected " + expected + ", got " + actual + ")");
    }

    // ---------------------------------------------------------------- checks

    static void rolesPerTable() {
        int[] informants = {0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 3};
        for (int p = 5; p <= 10; p++) {
            Game g = Game.create(p, new Random(p));
            int inf = 0, chief = 0;
            for (int i = 0; i < p; i++) {
                if (g.role(i) == Role.INFORMANT) inf++;
                if (g.role(i) == Role.CHIEF) chief++;
            }
            eq(informants[p], inf, "informants at " + p);
            eq(1, chief, "one chief at " + p);
            eq(17, g.deckSize(), "deck size");
        }
    }

    static void knowledge() {
        Game six = forced("FICFFF", "FFFFFF");
        eq(Arrays.asList(2), six.allies(1), "informant knows chief");
        eq(Arrays.asList(1), six.allies(2), "chief knows informant at 6");
        check(six.allies(0).isEmpty(), "family knows nobody");
        Game seven = forced("FICIFFF", "FFFFFF");
        eq(Arrays.asList(2, 3), seven.allies(1), "informant knows the others at 7");
        check(seven.allies(2).isEmpty(), "chief blind at 7");
    }

    static void powerTables() {
        Power[] five = {Power.NONE, Power.NONE, Power.RENSEIGNEMENT, Power.EXECUTION, Power.EXECUTION, Power.NONE};
        Power[] seven = {Power.NONE, Power.FILATURE, Power.SUCCESSION, Power.EXECUTION, Power.EXECUTION, Power.NONE};
        Power[] nine = {Power.FILATURE, Power.FILATURE, Power.SUCCESSION, Power.EXECUTION, Power.EXECUTION, Power.NONE};
        for (int k = 1; k <= 6; k++) {
            eq(five[k - 1], Rules.power(5, k), "5p slot " + k);
            eq(five[k - 1], Rules.power(6, k), "6p slot " + k);
            eq(seven[k - 1], Rules.power(7, k), "7p slot " + k);
            eq(seven[k - 1], Rules.power(8, k), "8p slot " + k);
            eq(nine[k - 1], Rules.power(9, k), "9p slot " + k);
            eq(nine[k - 1], Rules.power(10, k), "10p slot " + k);
        }
    }

    static void termLimits() {
        Game g = forced("FFFFFICF", "FFFFFFFFFFFF");
        pass(g, 3, Card.FAMILY); // Consigliere 0, Parrain 3
        eq(1, g.consigliere(), "rotation to seat 1");
        List<Integer> e = g.eligibleNominees();
        check(!e.contains(3), "last Parrain ineligible");
        check(!e.contains(0), "last Consigliere ineligible at 8");
        check(!e.contains(1), "cannot propose oneself");
        check(e.contains(2), "others eligible");
    }

    static void smallTableTermLimits() {
        Game g = forced("FFFFIC", "FFFFFFFFF");
        pass(g, 3, Card.FAMILY);
        List<Integer> e = g.eligibleNominees();
        check(!e.contains(3), "last Parrain ineligible at 6");
        check(e.contains(0), "last Consigliere eligible again at 6");
    }

    static void voteMajorityAndTie() {
        Game g = forced("FFFFFICF", "FFFFFFFFF");
        g.nominate(2);
        for (int i = 0; i < 4; i++) g.vote(i, true);
        check(g.phase() == Phase.VOTE, "waits for every vote");
        g.vote(0, false); // change of mind before the end
        eq(1, g.votesCast() > 0 ? 1 : 0, "votes kept");
        for (int i = 4; i < 8; i++) g.vote(i, i < 5); // seat 4 yes, others no: 4 yes (1,2,3,4) / 4 no
        check(!g.lastVotePassed(), "a tie is a refusal");
        eq(1, g.refusals(), "one refusal");
        eq(Phase.NOMINATION, g.phase(), "next nomination");
        eq(1, g.consigliere(), "next Consigliere after a refusal");
    }

    static void threeRefusalsLetTheDeckDecide() {
        Game g = forced("FFFFFICF", "FFFIFFFFF");
        pass(g, 4, Card.FAMILY);
        refuseRound(g);
        refuseRound(g);
        check(g.lastChance(), "last chance after two refusals");
        int before = g.informantCards();
        refuseRound(g);
        eq(before + 1, g.informantCards(), "top card placed on its own");
        check(g.lastPlacedByDeck(), "placed by the deck");
        eq(0, g.refusals(), "counter back to zero");
        eq(-1, g.lastParrain(), "term limits forgotten");
        eq(Phase.NOMINATION, g.phase(), "no power from the deck");
    }

    static void chiefElectedAfterThree() {
        Game g = forced("FFFFFICF", "IIIIIIIIIIIIIIIII");
        g.informantCards = 3;
        g.nominate(6);
        for (int i = 0; i < 8; i++) g.vote(i, true);
        eq(Outcome.CHIEF_ELECTED, g.outcome(), "chief elected Parrain wins");
        check(g.outcome().informants, "informants win");
    }

    static void chiefElectedBeforeThreeIsHarmless() {
        Game g = forced("FFFFFICF", "FFFIIIIII");
        g.informantCards = 2;
        g.nominate(6);
        for (int i = 0; i < 8; i++) g.vote(i, true);
        eq(Phase.DISCARD, g.phase(), "game goes on");
    }

    static void familyWinsOnFiveCards() {
        Game g = forced("FFFFFICF", "FFFFFFFFFFFFFFF");
        g.familyCards = 4;
        pass(g, 2, Card.FAMILY);
        eq(Outcome.FAMILY_CARDS, g.outcome(), "five family cards");
    }

    static void informantsWinOnSixCards() {
        Game g = forced("FFFFFICF", "IIIIIIIII");
        g.informantCards = 5;
        elect(g, 2);
        g.discard(0);
        g.enact(0);
        eq(Outcome.INFORMANT_CARDS, g.outcome(), "six informant cards");
    }

    static void executionOfChief() {
        Game g = forced("FFFFIC", "IIIIIIIII");
        g.informantCards = 3;
        pass(g, 2, Card.INFORMANT);
        eq(Power.EXECUTION, g.pendingPower(), "4th card executes at 6");
        g.execution(5);
        eq(Outcome.CHIEF_EXECUTED, g.outcome(), "family wins");
    }

    static void executionOfOther() {
        Game g = forced("FFFFIC", "IIIIIIIII");
        g.informantCards = 3;
        pass(g, 2, Card.INFORMANT);
        g.execution(1);
        check(!g.alive(1), "executed player is out");
        eq(2, g.consigliere(), "rotation skips nobody here");
        check(!g.eligibleNominees().contains(1), "dead cannot be proposed");
        g.nominate(g.eligibleNominees().get(0));
        for (int i = 0; i < 6; i++) if (g.alive(i)) g.vote(i, false);
        eq(3, g.consigliere(), "next Consigliere");
        refuseRound(g);
        refuseRound(g); // deck decides; Consigliere goes on
        boolean votedDead = false;
        try { g.nominate(g.eligibleNominees().get(0)); g.vote(1, true); } catch (IllegalArgumentException e) { votedDead = true; }
        check(votedDead, "dead player cannot vote");
    }

    static void filatureOncePerPlayer() {
        Game g = forced("FFFFFICFF", "IIIIIIIIIIIII");
        pass(g, 3, Card.INFORMANT);
        eq(Power.FILATURE, g.pendingPower(), "first card follows at 9");
        check(g.filature(6), "chief shows as informant");
        check(g.followed(6), "marked as followed");
        pass(g, 4, Card.INFORMANT);
        check(!g.filatureTargets().contains(6), "cannot follow twice");
        check(!g.filatureTargets().contains(g.consigliere()), "cannot follow oneself");
        check(!g.filature(2), "family shows as family");
    }

    static void renseignementShowsTopThree() {
        Game g = forced("FFFFIC", "IIIFIFIIIII");
        g.informantCards = 2;
        pass(g, 2, Card.INFORMANT); // hand I I I: discard I, keep I; deck now F I F I I I I I
        eq(Power.RENSEIGNEMENT, g.pendingPower(), "3rd card at 6");
        eq(Arrays.asList(Card.FAMILY, Card.INFORMANT, Card.FAMILY), g.peek(), "top three in order");
        g.renseignementDone();
        eq(Phase.NOMINATION, g.phase(), "round goes on");
        eq(1, g.consigliere(), "normal rotation");
    }

    static void successionThenRotationResumes() {
        Game g = forced("FFFFFICF", "IIIIIIIIIIIIII");
        g.informantCards = 2;
        pass(g, 3, Card.INFORMANT); // Consigliere 0
        eq(Power.SUCCESSION, g.pendingPower(), "3rd card at 8");
        g.succession(5);
        eq(5, g.consigliere(), "named Consigliere");
        refuseRound(g);
        eq(1, g.consigliere(), "rotation resumes after the one who used the power");
    }

    static void omertaAcceptedAndRefused() {
        Game g = forced("FFFFFICF", "IIIIIIIIIIIIIII");
        g.informantCards = 5;
        elect(g, 2);
        g.discard(0);
        check(g.omertaAvailable(), "Omertà at 5");
        g.askOmerta();
        g.answerOmerta(false);
        eq(Phase.ENACT, g.phase(), "refused: Parrain must choose");
        check(!g.omertaAvailable(), "only once per round");

        Game h = forced("FFFFFICF", "IIIIIIIIIIIIIII");
        h.informantCards = 5;
        elect(h, 2);
        h.discard(0);
        h.askOmerta();
        h.answerOmerta(true);
        eq(1, h.refusals(), "accepted Omertà counts as a refusal");
        eq(5, h.informantCards(), "no card placed");
        eq(Phase.NOMINATION, h.phase(), "next round");
        eq(3, h.discardSize(), "three cards discarded");

        Game k = forced("FFFFFICF", "FFFFFF");
        k.informantCards = 4;
        elect(k, 2);
        k.discard(0);
        check(!k.omertaAvailable(), "no Omertà before 5");
    }

    static void reshuffle() {
        Game g = forced("FFFFFICF", "FFFFF");
        g.discardPile.add(Card.INFORMANT);
        g.discardPile.add(Card.INFORMANT);
        pass(g, 2, Card.FAMILY); // deck 5 -> 2 left after the draw, refill before next draw
        eq(0, g.discardSize(), "discard shuffled back when under three");
        eq(6, g.deckSize(), "2 left + 2 old discards + 2 from this round");
    }

    static void saveLoadRoundTrip() {
        Game g = Game.create(8, new Random(42));
        elect(g, g.eligibleNominees().get(0));
        String saved = g.save();
        Game back = Game.load(saved, new Random(3));
        eq(saved, back.save(), "save, load, save gives the same text");
        eq(g.hand(), back.hand(), "hand kept");
        eq(g.phase(), back.phase(), "phase kept");
    }
}
