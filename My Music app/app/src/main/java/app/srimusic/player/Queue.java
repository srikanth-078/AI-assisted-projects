package app.srimusic.player;

import java.util.*;

/** Queue order is a snapshot. Editing a playlist doesn't change a track in progress. */
final class Queue<T> {
    final List<T> source = new ArrayList<>(), order = new ArrayList<>();
    int index;
    boolean shuffled;
    int repeat; // 0 stop at end, 1 repeat all, 2 repeat one

    T current() { return order.isEmpty() ? null : order.get(index); }

    void set(Collection<T> tracks, T start) {
        source.clear();
        source.addAll(new LinkedHashSet<>(tracks));
        order.clear();
        order.addAll(source);
        index = Math.max(0, order.indexOf(start));
        if (shuffled) shuffle(true);
    }

    void shuffle(boolean enabled) {
        T keep = current();
        shuffled = enabled;
        if (enabled && keep != null) {
            order.remove(keep);
            Collections.shuffle(order);
            order.add(0, keep);
        } else {
            order.clear();
            order.addAll(source);
        }
        index = Math.max(0, order.indexOf(keep));
    }

    void after(T t) {
        if (current() == null) { set(Collections.singleton(t), t); return; }
        if (Objects.equals(t, current())) return;
        T keep = current();
        for (List<T> list : Arrays.asList(source, order)) {
            list.remove(t);
            list.add(list.indexOf(keep)+1, t);
        }
        index = order.indexOf(keep);
    }

    boolean advance(int step, boolean automatic) {
        if (order.isEmpty()) return false;
        if (automatic && repeat == 2) return true;
        int n = index + step;
        if (automatic && n >= order.size() && repeat == 0) return false;
        index = Math.floorMod(n, order.size());
        return true;
    }

    static boolean accepts(String name, boolean directory) {
        return !directory && name != null && name.toLowerCase(Locale.ROOT).endsWith(".mp3");
    }

    // Numeric runs are compared by magnitude so Track 2 precedes Track 10.
    static int compareNames(String a, String b) {
        int i=0, j=0;
        while (i<a.length() && j<b.length()) {
            char x=a.charAt(i), y=b.charAt(j);
            if (digit(x) && digit(y)) {
                int k=i, l=j;
                while (i<a.length() && digit(a.charAt(i))) i++;
                while (j<b.length() && digit(b.charAt(j))) j++;
                while (k<i-1 && a.charAt(k)=='0') k++;
                while (l<j-1 && b.charAt(l)=='0') l++;
                int d=(i-k)-(j-l);
                if (d!=0) return d;
                for (; k<i; k++,l++) if (a.charAt(k)!=b.charAt(l)) return a.charAt(k)-b.charAt(l);
            } else {
                int d=Character.toLowerCase(x)-Character.toLowerCase(y);
                if (d!=0) return d;
                i++; j++;
            }
        }
        int remaining=(a.length()-i)-(b.length()-j);
        return remaining!=0 ? remaining : a.compareTo(b);
    }
    private static boolean digit(char c) { return c>='0' && c<='9'; }
}
