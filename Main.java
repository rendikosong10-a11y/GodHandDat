package nnoel.dat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.*;
import java.util.*;

public class Main extends Activity {
    private static final String DIR = DocumentsContract.Document.MIME_TYPE_DIR;
    private Uri tree;
    private TextView log;
    private Button pick, unpack, repack;

    private static final class Doc {
        String name;
        Uri uri;
        String id;
        boolean dir;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32, 48, 32, 32);
        TextView title = new TextView(this);
        title.setText("DAT SEMUA\nCREATED BY NNOELXD");
        title.setTextSize(22);
        box.addView(title);
        pick = button(box, "1. Pilih folder");
        unpack = button(box, "2. Unpack semua");
        repack = button(box, "3. Repack semua");
        log = new TextView(this);
        log.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        box.addView(scroll);
        setContentView(box);

        String saved = getPreferences(MODE_PRIVATE).getString("tree", null);
        if (saved != null) tree = Uri.parse(saved);
        log.setText(tree == null ? "Pilih folder yang berisi file .dat" : "Folder terakhir siap dipakai.");

        pick.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1));
        unpack.setOnClickListener(v -> run(true));
        repack.setOnClickListener(v -> run(false));
    }

    private Button button(LinearLayout box, String text) {
        Button b = new Button(this);
        b.setText(text);
        box.addView(b);
        return b;
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        tree = data.getData();
        getContentResolver().takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        getPreferences(MODE_PRIVATE).edit().putString("tree", tree.toString()).apply();
        log.setText("Folder dipilih.");
    }

    private void run(final boolean isUnpack) {
        if (tree == null) {
            log.setText("Pilih folder dulu.");
            return;
        }
        busy(true);
        log.setText("");
        new Thread(() -> {
            try {
                String rootId = DocumentsContract.getTreeDocumentId(tree);
                List<Doc> files = list(rootId);
                int count = 0;
                for (Doc f : files) {
                    String low = f.name.toLowerCase(Locale.US);
                    if (f.dir || !low.endsWith(".dat") || low.endsWith("_new.dat")) continue;
                    count++;
                    try {
                        if (isUnpack) unpackOne(rootId, files, f);
                        else repackOne(rootId, files, f);
                    } catch (Throwable e) {
                        say(f.name + ": GAGAL, " + e.getMessage());
                    }
                }
                say(count == 0 ? "Tidak ada file .dat di folder ini." : "\nSELESAI");
            } catch (Throwable e) {
                say("GAGAL: " + e.getMessage());
            }
            runOnUiThread(() -> {
                busy(false);
                new AlertDialog.Builder(this).setMessage("Selesai. Baca catatan di layar.")
                        .setPositiveButton("OK", null).show();
            });
        }).start();
    }

    private void busy(boolean b) {
        pick.setEnabled(!b);
        unpack.setEnabled(!b);
        repack.setEnabled(!b);
        if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void say(final String s) {
        runOnUiThread(() -> log.append(s + "\n"));
    }

    private static String base(String file) {
        return file.substring(0, file.lastIndexOf('.'));
    }

    private static Doc find(List<Doc> list, String name) {
        for (Doc d : list) if (d.name.equalsIgnoreCase(name)) return d;
        return null;
    }

    private void unpackOne(String rootId, List<Doc> files, Doc f) throws IOException {
        String folder = base(f.name);
        if (find(files, folder) != null) {
            say(f.name + ": DILEWATI, folder \"" + folder + "\" sudah ada (agar file Anda tidak tertimpa).");
            return;
        }
        Dat dat = new Dat(read(f.uri));
        Uri dir = create(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), DIR, folder);
        int made = 0;
        for (int i = 0; i < dat.n; i++) {
            if (!dat.main[i]) continue;
            write(create(dir, "application/octet-stream", dat.name(i)), dat.get(i));
            if (++made % 50 == 0) say(f.name + ": " + made + " file...");
        }
        say(f.name + ": unpack selesai, " + made + " file di folder " + folder);
    }

    private void repackOne(String rootId, List<Doc> files, Doc f) throws IOException {
        Doc folder = find(files, base(f.name));
        if (folder == null || !folder.dir) {
            say(f.name + ": DILEWATI, belum di-unpack.");
            return;
        }
        Dat dat = new Dat(read(f.uri));
        byte[] out = dat.data.clone();
        boolean[] seen = new boolean[dat.n];
        List<String> errors = new ArrayList<>();
        int changed = 0;
        for (Doc d : list(folder.id)) {
            if (d.dir) continue;
            int i = dat.index(d.name);
            if (i < 0) {
                errors.add(d.name + ": nama/jenis tidak cocok");
                continue;
            }
            if (seen[i]) {
                errors.add(d.name + ": ada dua file untuk nomor yang sama");
                continue;
            }
            seen[i] = true;
            byte[] rep = read(d.uri);
            if (!dat.main[i]) {
                if (rep.length > 0 && !Arrays.equals(rep, dat.get(i)))
                    errors.add(d.name + ": entri ini berbagi data, ganti nomor sesudahnya");
                continue;
            }
            if (rep.length == 0) {
                errors.add(d.name + ": file kosong (0 byte)");
            } else if (rep.length > dat.len[i]) {
                errors.add(d.name + ": lebih besar " + (rep.length - dat.len[i]) + " byte (batas " + dat.len[i] + ")");
            } else if (!Arrays.equals(rep, dat.get(i))) {
                dat.put(out, i, rep);
                changed++;
            }
        }
        if (!errors.isEmpty()) {
            say(f.name + ": DIBATALKAN, tidak disimpan:");
            for (String e : errors) say("  - " + e);
            return;
        }
        String target = base(f.name) + "_new.dat";
        Doc old = find(files, target);
        if (old != null) DocumentsContract.deleteDocument(getContentResolver(), old.uri);
        Uri uri = create(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), "application/octet-stream", target);
        write(uri, out);
        if (!Arrays.equals(out, read(uri))) throw new IOException("isi tersimpan tidak cocok");
        say(f.name + ": " + changed + " entri diganti, disimpan " + target + " (" + out.length + " byte, sama dengan asli)");
    }

    private List<Doc> list(String parentId) throws IOException {
        List<Doc> result = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        try (Cursor c = getContentResolver().query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) throw new IOException("folder tidak bisa dibaca");
            while (c.moveToNext()) {
                Doc d = new Doc();
                d.id = c.getString(0);
                d.name = c.getString(1);
                d.dir = DIR.equals(c.getString(2));
                d.uri = DocumentsContract.buildDocumentUriUsingTree(tree, d.id);
                result.add(d);
            }
        }
        return result;
    }

    private Uri create(Uri parent, String mime, String name) throws IOException {
        Uri u = DocumentsContract.createDocument(getContentResolver(), parent, mime, name);
        if (u == null) throw new IOException("gagal membuat " + name);
        return u;
    }

    private byte[] read(Uri u) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                if (out.size() > 64 * 1024 * 1024) throw new IOException("file terlalu besar");
            }
            return out.toByteArray();
        }
    }

    private void write(Uri u, byte[] bytes) throws IOException {
        try (OutputStream out = getContentResolver().openOutputStream(u, "wt")) {
            out.write(bytes);
        }
    }
}
