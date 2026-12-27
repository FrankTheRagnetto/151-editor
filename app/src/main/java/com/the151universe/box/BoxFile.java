package com.the151universe.box;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Un file sulla Box (un deposito SFTP) con la chiave di UN apparecchio (#ta01, 01/12/2026).
 * Java puro (niente android.*): le prove lo accendono sul PC contro un sshd finto.
 * Lo stesso file, byte per byte, vive in 151 Health e in 151 Editor: si cambia in tutti e due o in nessuno.
 *
 *  - Solo la Box consegnata: StrictHostKeyChecking=yes con le impronte arrivate con la chiave.
 *  - Porta 23 e, se non risponde (operatori mobili, 26/10), la riserva 22; quella buona si ricorda.
 *  - Ogni percorso resta DENTRO [base]: niente «..», niente «/» in testa, niente a capo.
 *  - putAtomic: file temporaneo accanto, poi rinomina (posix-rename se la Box lo dà): chi legge vede
 *    il file vecchio o quello nuovo, mai uno a metà.
 */
public final class BoxFile implements AutoCloseable {

    /** Una voce di un elenco: nome, byte, ultima modifica (secondi). */
    public static final class Voce {
        public final String nome; public final long peso, quando;
        Voce(String nome, long peso, long quando) { this.nome = nome; this.peso = peso; this.quando = quando; }
    }

    private final String host, user, chiave, noti, base;
    private final int porta, riserva;
    private int buona = 0;
    private Session sessione;
    private ChannelSftp canale;

    /** porta 23 + riserva 22 per la Box vera; riserva 0 = nessuna. chiavePem = la chiave privata (PEM), noti = righe known_hosts. */
    public BoxFile(String host, int porta, int riserva, String user, String chiavePem, String noti, String base) {
        this.host = host; this.porta = porta; this.riserva = riserva; this.user = user;
        this.chiave = chiavePem; this.noti = noti;
        this.base = base == null ? "" : base.replaceAll("/+$", "");
    }

    /** Vero se rel è un percorso ammesso dentro la base. */
    public static boolean sicuro(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/")) return false;
        for (int i = 0; i < rel.length(); i++) if (rel.charAt(i) < 0x20) return false;
        for (String s : rel.split("/", -1)) if (s.isEmpty() || s.equals(".") || s.equals("..")) return false;
        return true;
    }

    private String abs(String rel) throws IOException {
        if (!sicuro(rel)) throw new IOException("path not allowed");
        return base.isEmpty() ? rel : base + "/" + rel;
    }

    private Session collega(int p) throws JSchException {
        JSch j = new JSch();
        j.addIdentity("151-box", chiave.getBytes(StandardCharsets.UTF_8), null, null);
        j.setKnownHosts(new ByteArrayInputStream(noti.getBytes(StandardCharsets.UTF_8)));
        Session s = j.getSession(user, host, p);
        s.setConfig("StrictHostKeyChecking", "yes");
        s.setConfig("PreferredAuthentications", "publickey");
        s.setConfig("server_host_key", "ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256");
        s.setConfig("kex", "diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512,diffie-hellman-group18-sha512");
        s.setConfig("PubkeyAcceptedAlgorithms", "ecdsa-sha2-nistp256");
        s.setServerAliveInterval(20_000);
        s.connect(p == riserva ? 20_000 : 12_000);
        return s;
    }

    private synchronized ChannelSftp sftp() throws IOException {
        try {
            if (canale != null && canale.isConnected() && sessione != null && sessione.isConnected()) return canale;
            close();
            int prima = buona != 0 ? buona : porta;
            try { sessione = collega(prima); buona = prima; }
            catch (JSchException e) {
                int altra = prima == porta ? riserva : porta;
                if (altra == 0 || altra == prima) throw e;
                sessione = collega(altra); buona = altra;
            }
            canale = (ChannelSftp) sessione.openChannel("sftp");
            canale.connect(15_000);
            return canale;
        } catch (JSchException e) {
            close();
            throw new IOException("Box not reachable: " + e.getMessage(), e);
        }
    }

    private static boolean manca(SftpException e) { return e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE; }

    /** I byte del file, o null se non c'è. */
    public synchronized byte[] get(String rel) throws IOException {
        String a = abs(rel);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try { sftp().get(a, out); return out.toByteArray(); }
        catch (SftpException e) { if (manca(e)) return null; throw new IOException("Box: error " + e.id, e); }
    }

    /** Scrive tutto il file in un colpo: temporaneo accanto, poi rinomina sopra quello vecchio. */
    public synchronized void putAtomic(String rel, byte[] dati) throws IOException {
        String a = abs(rel);
        ChannelSftp c = sftp();
        int sl = a.lastIndexOf('/');
        if (sl > 0) cartelle(c, a.substring(0, sl));
        String tmp = a + ".tmp-" + Long.toHexString(System.nanoTime());
        try {
            c.put(new ByteArrayInputStream(dati), tmp);
            try { c.rename(tmp, a); }
            catch (SftpException e) {   // SFTP v3 senza posix-rename: il bersaglio va tolto prima
                try { c.rm(a); } catch (SftpException ignorata) { }
                c.rename(tmp, a);
            }
        } catch (SftpException e) {
            try { c.rm(tmp); } catch (SftpException ignorata) { }
            throw new IOException("Box: error " + e.id, e);
        }
    }

    private static void cartelle(ChannelSftp c, String dir) {
        StringBuilder p = new StringBuilder(dir.startsWith("/") ? "/" : "");
        for (String s : dir.split("/")) {
            if (s.isEmpty()) continue;
            p.append(p.length() == 0 || p.charAt(p.length() - 1) == '/' ? "" : "/").append(s);
            try { c.stat(p.toString()); } catch (SftpException e) { try { c.mkdir(p.toString()); } catch (SftpException ignorata) { } }
        }
    }

    /** I file (non le cartelle) di una cartella; vuoto se la cartella non c'è. */
    public synchronized List<Voce> list(String relDir) throws IOException {
        String a = abs(relDir);
        List<Voce> out = new ArrayList<>();
        try {
            Vector<?> v = sftp().ls(a);
            for (Object o : v) {
                ChannelSftp.LsEntry e = (ChannelSftp.LsEntry) o;
                SftpATTRS at = e.getAttrs();
                if (at.isDir() || e.getFilename().startsWith(".")) continue;
                out.add(new Voce(e.getFilename(), at.getSize(), at.getMTime()));
            }
        } catch (SftpException e) { if (!manca(e)) throw new IOException("Box: error " + e.id, e); }
        return out;
    }

    public synchronized void rename(String da, String a) throws IOException {
        try { sftp().rename(abs(da), abs(a)); } catch (SftpException e) { throw new IOException("Box: error " + e.id, e); }
    }

    /** Toglie il file; già assente = va bene. */
    public synchronized void remove(String rel) throws IOException {
        try { sftp().rm(abs(rel)); } catch (SftpException e) { if (!manca(e)) throw new IOException("Box: error " + e.id, e); }
    }

    /** gzip, per i file «.json.gz» (in chiaro sulla Box: decisione del 01/12, niente cifratura in più). */
    public static byte[] gz(byte[] chiaro) throws IOException {
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(z)) { g.write(chiaro); }
        return z.toByteArray();
    }

    public static byte[] ungz(byte[] z) throws IOException {
        try (InputStream g = new GZIPInputStream(new ByteArrayInputStream(z))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = g.read(b)) > 0; ) out.write(b, 0, n);
            return out.toByteArray();
        }
    }

    /** La porta che ha risposto (0 = nessuna ancora). */
    public synchronized int portaBuona() { return buona; }

    @Override
    public synchronized void close() {
        if (canale != null) try { canale.disconnect(); } catch (Exception ignorata) { }
        if (sessione != null) try { sessione.disconnect(); } catch (Exception ignorata) { }
        canale = null; sessione = null;
    }
}
