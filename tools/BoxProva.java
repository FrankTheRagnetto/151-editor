import com.the151universe.box.BoxFile;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * La Box dell'Editor (#ta01) sul PC: BoxFile (copia identica di 151 Health) contro un sshd usa-e-getta acceso da
 * tools/test.sh (solo 127.0.0.1, chiavi fatte sul momento, nessun file vero).
 *
 *   java -cp <jsch>:<kotlin-stdlib>:<classi> BoxProva <porta sshd> <porta chiusa> <utente> <chiave> <known> <known sbagliato> <cartella>
 */
public class BoxProva {
    static int falliti = 0;
    static void check(boolean c, String m) {
        System.out.println((c ? "  ok  " : "  NO  ") + m);
        if (!c) falliti++;
    }
    static String leggi(String p) throws IOException { return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8); }
    static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static String s(byte[] x) { return x == null ? null : new String(x, StandardCharsets.UTF_8); }

    /** Lo stesso adattatore di BoxEditor.Remoto, in Java. */
    public static void main(String[] a) throws Exception {
        int porta = Integer.parseInt(a[0]), chiusa = Integer.parseInt(a[1]);
        String user = a[2], chiave = leggi(a[3]), noti = leggi(a[4]), sbagliati = leggi(a[5]), dir = a[6];
        String base = dir + "/.151-sync/editor/editor/prova";   // <base>/editor/<prova|dati>, come Health (<base>/health/<dir>)

        check(BoxFile.sicuro("grafica/b1.txt") && !BoxFile.sicuro("../x") && !BoxFile.sicuro("/etc/passwd")
            && !BoxFile.sicuro("a//b") && !BoxFile.sicuro("a/./b") && !BoxFile.sicuro("a\nb") && !BoxFile.sicuro(""),
            "BoxFile.sicuro: niente «..», «/» in testa, vuoti, a capo");

        try (BoxFile f = new BoxFile("127.0.0.1", porta, 0, user, chiave, noti, base)) {
            check(f.get("grafica/nessuno.txt") == null, "un file che non c'è → null");
            check(f.list("grafica").isEmpty(), "elenco di una cartella che non c'è → vuoto");
            f.putAtomic("grafica/b1.txt", b("uno"));
            check("uno".equals(s(f.get("grafica/b1.txt"))), "putAtomic crea le cartelle e scrive; get rilegge uguale");
            f.putAtomic("grafica/b1.txt", b("due, più lungo"));
            check("due, più lungo".equals(s(f.get("grafica/b1.txt"))), "putAtomic sopra un file che c'è lo rimpiazza");
            List<BoxFile.Voce> l = f.list("grafica");
            check(l.size() == 1 && l.get(0).nome.equals("b1.txt") && l.get(0).peso == b("due, più lungo").length && l.get(0).quando > 0,
                "elenco: un file, nome, peso, data; nessun temporaneo rimasto");
            String[] resti = new File(base + "/grafica").list();
            check(resti != null && resti.length == 1, "sul disco della Box finta nessun .tmp- lasciato indietro");
            f.remove("grafica/b1.txt"); f.remove("grafica/b1.txt");
            check(f.get("grafica/b1.txt") == null, "remove (anche due volte)");
            boolean fuori = false;
            try { f.get("../segreto"); } catch (IOException e) { fuori = true; }
            check(fuori, "get(\"../segreto\") rifiutato prima di andare in rete");
        }
        try (BoxFile f = new BoxFile("127.0.0.1", chiusa, porta, user, chiave, noti, base)) {
            f.putAtomic("x.txt", b("x"));
            check("x".equals(s(f.get("x.txt"))) && f.portaBuona() == porta, "porta principale chiusa → la riserva risponde (23 → 22 in 4G)");
            f.remove("x.txt");
        }
        boolean rifiutata = false;
        try (BoxFile f = new BoxFile("127.0.0.1", porta, 0, user, chiave, sbagliati, base)) { f.get("grafica/b1.txt"); }
        catch (IOException e) { rifiutata = true; }
        check(rifiutata, "un server con un'altra impronta è rifiutato (non è la Box consegnata)");

        System.out.println(falliti == 0 ? "TUTTO VERDE" : falliti + " FALLITI");
        System.exit(falliti == 0 ? 0 : 1);
    }
}
