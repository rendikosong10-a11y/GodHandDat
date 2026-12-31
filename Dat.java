package nnoel.dat;

import java.util.*;

/** Logika .dat God Hand. Posisi semua entri selalu sama dengan file asli. */
final class Dat {
    final byte[] data;
    final int n;
    final int[] off, len;
    final String[] ext;
    /** true = entri ini pemilik data; false = berbagi data dengan entri sesudahnya */
    final boolean[] main;

    Dat(byte[] d) {
        data = d;
        if (d.length < 12) throw new IllegalArgumentException("Bukan file DAT God Hand");
        n = le(0);
        if (n < 1 || n > 20000 || 4L + 8L * n > d.length)
            throw new IllegalArgumentException("Bukan file DAT God Hand");
        off = new int[n];
        len = new int[n];
        ext = new String[n];
        main = new boolean[n];
        TreeSet<Integer> starts = new TreeSet<>();
        Map<Integer, Integer> owner = new HashMap<>();
        for (int i = 0; i < n; i++) {
            off[i] = le(4 + 4 * i);
            if (off[i] != 0) {
                if (off[i] < 4 + 8 * n || off[i] > d.length)
                    throw new IllegalArgumentException("Daftar DAT rusak");
                starts.add(off[i]);
                owner.put(off[i], i);
            }
            StringBuilder s = new StringBuilder();
            for (int k = 0; k < 4; k++) {
                char c = (char) (d[4 + 4 * n + 4 * i + k] & 255);
                if (c < 128 && Character.isLetterOrDigit(c)) s.append(c);
            }
            ext[i] = s.length() == 0 ? "BIN" : s.toString();
        }
        starts.add(d.length);
        for (int i = 0; i < n; i++) {
            if (off[i] == 0 || off[i] >= d.length) continue;
            len[i] = starts.higher(off[i]) - off[i];
            main[i] = owner.get(off[i]) == i;
        }
    }

    private int le(int p) {
        return (data[p] & 255) | (data[p + 1] & 255) << 8 | (data[p + 2] & 255) << 16 | (data[p + 3] & 255) << 24;
    }

    String name(int i) {
        return String.format(Locale.US, "%03d.%s", i, ext[i]);
    }

    byte[] get(int i) {
        return Arrays.copyOfRange(data, off[i], off[i] + len[i]);
    }

    /** Nomor entri dari nama "001.MD" atau "pl00_0001.MD"; -1 jika tidak cocok. */
    int index(String file) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(?:pl[0-9a-zA-Z]{2}_)?(\\d{1,5})(?:[^0-9].*)?\\.([A-Za-z0-9]+)$").matcher(file);
        if (!m.matches()) return -1;
        int i = Integer.parseInt(m.group(1));
        return i < n && ext[i].equalsIgnoreCase(m.group(2)) ? i : -1;
    }

    /** Menimpa slot di salinan. Sisa slot diisi nol. */
    void put(byte[] out, int i, byte[] rep) {
        if (rep.length > len[i]) throw new IllegalArgumentException("lebih besar");
        System.arraycopy(rep, 0, out, off[i], rep.length);
        Arrays.fill(out, off[i] + rep.length, off[i] + len[i], (byte) 0);
    }
}
