package app.pochette.tv.sonos;

import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Date;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Checks the certificate of a Sonos speaker on its local API (https and wss, port 1443).
 *
 * The speakers do not use a public certificate authority: each one shows a certificate made for it
 * ("O=Sonos, Inc", "OU=Sonos Devices", CN = the speaker's id) and issued by the Sonos device authority
 * ("Sonos Device Authentication Root CA"). So the system trust store is asked first, and when it refuses
 * the certificate must be a current Sonos device certificate, else the connection is refused.
 * Pochette only talks to private LAN addresses on this port (SonosWs.isLan).
 */
final class SonosTrust implements X509TrustManager {

    private final X509TrustManager system;

    SonosTrust() {
        X509TrustManager s = null;
        try {
            TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            f.init((KeyStore) null);
            for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) { s = (X509TrustManager) t; break; }
        } catch (Exception e) {
            s = null;
        }
        system = s;
    }

    @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        throw new CertificateException("no client certificates here");
    }

    @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        if (chain == null || chain.length == 0) throw new CertificateException("no certificate");
        if (authType == null || authType.length() == 0) throw new CertificateException("no key exchange");
        if (system != null) {
            try { system.checkServerTrusted(chain, authType); return; }     // a public certificate, should Sonos use one some day
            catch (CertificateException notPublic) { /* a speaker's own certificate: checked below */ }
        }
        checkSonos(chain[0], new Date());
    }

    /** The certificate of a Sonos speaker: issued by a Sonos device authority, for a Sonos device, valid now. */
    static void checkSonos(X509Certificate leaf, Date now) throws CertificateException {
        leaf.checkValidity(now);                                             // expired or not yet valid: refused
        String issuer = leaf.getIssuerX500Principal().getName(), subject = leaf.getSubjectX500Principal().getName();
        if (!sonosOrg(issuer) || !attr(issuer, "CN").startsWith("Sonos "))
            throw new CertificateException("not issued by Sonos: " + issuer);
        if (!sonosOrg(subject) || !"Sonos Devices".equals(attr(subject, "OU")))
            throw new CertificateException("not a Sonos device: " + subject);
        String cn = attr(subject, "CN");
        if (!cn.matches("[0-9A-Fa-f]{12}")) throw new CertificateException("not a Sonos device id: " + cn);
        if (leaf.getBasicConstraints() >= 0) throw new CertificateException("an authority, not a speaker");
    }

    private static boolean sonosOrg(String dn) {
        String o = attr(dn, "O").replace("\\", "");
        return o.equals("Sonos, Inc") || o.equals("Sonos, Inc.") || o.equals("Sonos Inc");
    }

    /** One attribute of a distinguished name (RFC 2253 form), "" when absent. */
    static String attr(String dn, String key) {
        int i = 0, n = dn.length();
        while (i < n) {
            int eq = dn.indexOf('=', i);
            if (eq < 0) return "";
            String k = dn.substring(i, eq).trim();
            StringBuilder v = new StringBuilder();
            int j = eq + 1;
            boolean quoted = j < n && dn.charAt(j) == '"';
            if (quoted) j++;
            for (; j < n; j++) {
                char ch = dn.charAt(j);
                if (ch == '\\' && j + 1 < n) { v.append(dn.charAt(++j)); continue; }
                if (quoted && ch == '"') { j++; break; }
                if (!quoted && (ch == ',' || ch == '+')) break;
                v.append(ch);
            }
            while (j < n && dn.charAt(j) != ',') j++;
            if (k.equalsIgnoreCase(key)) return v.toString().trim();
            i = j + 1;
        }
        return "";
    }

    @Override public X509Certificate[] getAcceptedIssuers() {
        return system != null ? system.getAcceptedIssuers() : new X509Certificate[0];
    }
}
