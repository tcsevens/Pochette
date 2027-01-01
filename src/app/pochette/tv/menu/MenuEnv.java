package app.pochette.tv.menu;

import android.app.Activity;

import app.pochette.tv.core.Prefs;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.ui.MenuOverlay;
import app.pochette.tv.ui.NowPlayingView;

import java.util.List;

/** What the menu sections need from the app; implemented by the main activity. */
public interface MenuEnv {
    Activity activity();
    Prefs prefs();
    NowPlayingView view();
    MenuOverlay menu();
    /** Shows the phone page where the birthday of an ambiance is typed. */
    void birthdayForm(app.pochette.tv.party.BirthdayFormServer f);
    /** "Happy birthday" on the screen. */
    void celebrate(String name, int age);
    /** Applies the screen brightness (Prefs.dim). */
    void setDim(int level);
    /** Music was launched from Pochette (favourite, playlist, ambiance): the remote mode may turn itself on later. */
    void musicStarted();
    /** A setting of the remote mode changed. */
    void remoteChanged();
    /** Sets the services up, from Playlists; it comes back there. */
    void addService();
    /** Tells why the circle of Apple Music only holds favourites. */
    void appleGuide();
    /** The running poller, or null while the app is stopped. */
    Poller poller();
    /** The rooms of the last snapshot (empty before the first one). */
    List<SonosClient.Room> rooms();
    /** UUID of the coordinator of the playing group, or null. */
    String coordinatorUuid();
    /** Starts or stops the background service that brings the app forward when music starts. */
    /** The Games section controller (also owns the shared-queue page). */
    GamesMenu games();
    /** The permanent queue code was turned on or off. */
    void queueQrChanged();
    /** A music service is ready for the guests: the shared queue can work. */
    boolean queueReady();

    /** Shows the "UPnP is switched off" warning. */
    void showUpnpWarning();
    /** Weather mode: refresh now and restart the timer. */
    void weatherRefresh(boolean menuAfter);
    /** Starts or stops the demo that walks through every weather background. */
    void weatherDemo(boolean on);
    /** Kitchen timer: start one (milliseconds) or cancel the running one. */
    void timerStart(long ms);
    void timerCancel();
}
