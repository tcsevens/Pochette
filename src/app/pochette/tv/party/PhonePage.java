package app.pochette.tv.party;

import app.pochette.tv.core.T;

/** The look shared by the pages a phone opens after a scan: the colour of the screen of the television, big words, round buttons. */
final class PhonePage {
    static final String VIOLET = "#3a0ca3,#7b1fe0 48%,#e0287d", PINK = "#7a0f3c,#e0287d 48%,#ff8a3d", TEAL = "#05445e,#0a7d8c 48%,#14b8a6", BLUE = "#16213e,#33418f 48%,#5b7cff", ORANGE = "#8a2a06,#d9540f 48%,#f59a1b";

    private PhonePage() {}

    /** Everything up to the title; {@code css}: what this page alone needs. */
    static String top(String colours, String tag, String title, String css) {
        String first = colours.substring(0, 7);
        return "<!doctype html><html lang=\"" + T.locale().getLanguage() + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta name=\"theme-color\" content=\"" + first + "\"><title>Pochette</title><style>"
                + "*{box-sizing:border-box}html{background:" + first + "}body{font-family:system-ui,-apple-system,Roboto,sans-serif;color:#fff;margin:0 auto;padding:28px 20px 48px;max-width:640px;font-size:17px;line-height:1.45;-webkit-tap-highlight-color:transparent}"
                + "body:before{content:'';position:fixed;top:0;left:0;right:0;height:100vh;z-index:-1;background:linear-gradient(155deg," + colours + ")}"      // a fixed layer: the colour stays put while the page scrolls
                + ".t{font-size:13px;font-weight:700;letter-spacing:.1em;text-transform:uppercase;color:" + (ORANGE.equals(colours) ? "#fff" : "#ffe14d") + "}h1{font-size:32px;line-height:1.12;margin:4px 0 16px;letter-spacing:-.01em}h2{font-size:21px;margin:0 0 6px}p{margin:0 0 16px}"
                + "label{display:block;font-weight:600;margin:18px 0 0}input:not([type=checkbox]):not([type=file]),textarea{display:block;width:100%;margin-top:8px;padding:15px 18px;font:inherit;font-weight:400;font-size:17px;border:0;border-radius:18px;background:#fff;color:#2a0845}"
                + "input::placeholder{color:#8a7a9c}input:focus{outline:3px solid #ffe14d}input[type=file]{display:block;width:100%;margin-top:14px;font:inherit;font-size:15px;color:#fff}"
                + "input::file-selector-button{font:inherit;font-weight:600;color:#fff;background:rgba(255,255,255,.22);border:0;border-radius:99px;padding:11px 18px;margin-right:12px}"
                + "button,a.b{display:inline-block;font:inherit;font-weight:700;text-align:center;text-decoration:none;border:0;border-radius:99px;padding:14px 26px;margin:18px 10px 4px 3px;background:#fff;color:#2a0845;box-shadow:0 0 0 3px #ffe14d}"
                + "button.g,a.g{background:rgba(255,255,255,.22);color:#fff;box-shadow:none;margin-left:0}button:active,a.b:active{transform:scale(.97)}"
                + ".s{background:rgba(20,5,40,.28);border-radius:24px;padding:20px;margin:0 0 16px}.n{font-size:15px;color:rgba(255,255,255,.84)}"
                + ".m,.e{display:flex;align-items:center;gap:12px;background:#fff;color:#2a0845;font-weight:600;border-radius:22px;padding:13px 18px;margin:0 0 18px}.e{color:#c0182b}"
                + ".m:before,.e:before{content:'\\2713';flex:none;width:28px;height:28px;line-height:28px;border-radius:50%;text-align:center;color:#fff;background:#0e9f5b}.e:before{content:'!';background:#c0182b}"
                + css + "</style></head><body><div class=\"t\">" + esc(tag) + "</div><h1>" + esc(title) + "</h1>";
    }

    static String done(String text) { return "<div class=\"m\">" + esc(text) + "</div>"; }
    static String wrong(String text) { return "<div class=\"e\">" + esc(text) + "</div>"; }
    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
}
