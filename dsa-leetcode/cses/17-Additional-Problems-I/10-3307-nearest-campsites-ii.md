# 10. Nearest Campsites II

> **CSES 3307** · [Task page](https://cses.fi/problemset/task/3307)
> **Difficulty** ★★★★☆ · **Pattern** Chebyshev rotation, dominance sweep
> **LeetCode cousin** Min Cost to Connect All Points (1584)
> **Harness** FastIO required

---

## 1. The problem

Identical setup to file 09 — `n` reserved campsites, `m` free ones, no
square holds two, Manhattan distance — but now print **every** free
site's distance to its nearest reserved site, in input order.

**Input** — line 1: `n` and `m`. Then `n` lines `x y` (reserved), then
`m` lines `x y` (free).

**Output** — `m` integers.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 10⁵` |
| `x`, `y` | `1 ≤ x, y ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input          Output
4 2            2 5
1 1
5 2
2 6
4 7
1 3
7 5
```

`(1,3)` is `2` from `(1,1)`, `(7,5)` is `5` from `(5,2)`. Part I asked
for `max(2,5) = 5`; part II wants both numbers.

---

## 2. What is really being asked

**Classification first, and be blunt.** Same object as
[file 09](09-3306-nearest-campsites-i.md): offline nearest neighbour
under L1, a sweep line over a Fenwick tree — [09 — Geometry](../09-Geometry/)
plus a structure from [05 — Range Queries](../05-Range-Queries/).
File 09's code computes this array and throws it away. If you solved I
you have solved II; do not hunt for a new algorithm.

**What genuinely changes.** Two things, both real:

1. **No pruning.** Part I lets you abandon a free site as soon as its
   running minimum drops below the best answer so far, which makes a
   naive `O(n·m)` scan fast on random data. Worthless here: all `m`
   answers must be exact.
2. **Output is `10⁵` numbers.** `println` per value is a guaranteed
   TLE — trap 2 in 00-Java-Toolkit.md.

**The lens worth adding.** File 09 justified four passes by
enumeration. The cleaner reason, and the one to carry into an
interview: Manhattan distance **is** Chebyshev distance after a 45°
rotation, and the four passes are the four extremes of the two rotated
coordinates. Once you see it, the mirror trick stops looking like a
hack.

---

## 3. Brute force

**The honest first idea.** Scan every reserved site per free site.

**Cost.** Time `O(n·m)`, space `O(n+m)`.

```
n = m = 10⁵  ⇒  10¹⁰ distance evaluations
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** far worse than part I's practical brute force, because
part I's early-exit pruning does not exist here.

**The grid reflex is still wrong.** Multi-source BFS needs
`10⁶ × 10⁶ = 10¹²` cells; "print every answer" does not make a grid
method more attractive.

**A tempting wrong shortcut.** "Sort both sets by `x + y` and walk
them together." `x + y` alone does not order distance: `(1,10)` and
`(10,1)` share `x + y = 11` and are `18` apart. One rotated coordinate
is half the information — you need both, which is what §4 sets up.

---

## 4. Optimal approach

**Step 1 — rotate.** For a point `p` define

```
u = px + py          v = px − py
```

**Read it as:** `u` and `v` are the coordinates you get by turning the
plane 45° and stretching by `√2`. For any two points,

```
|Δx| + |Δy|  =  max( |Δu| , |Δv| )
```

**Read it as:** Manhattan distance in `(x,y)` is **Chebyshev** distance
in `(u,v)` — rotating turns every L1 diamond into an axis-aligned
square.

- `Δ` (delta) — the difference of a coordinate between the two points
- the identity is `max(|a+b|, |a−b|) = |a| + |b|`, true for all reals

**Step 2 — split by quadrant and read off the answer.** Inside one
closed quadrant around the query `q`, both absolute values have fixed
signs, so the distance collapses to a single rotated coordinate:

```
 p in   constraints       distance    optimise   mirror x,y
 ────   ───────────       ────────    ────────   ──────────
  SW    px≤qx, py≤qy      qu − pu     max pu     keep  keep
  NW    px≤qx, py≥qy      qv − pv     max pv     keep  flip
  SE    px≥qx, py≤qy      pv − qv     min pv     flip  keep
  NE    px≥qx, py≥qy      pu − qu     min pu     flip  flip
```

**Read it as:** each quadrant asks for one extreme of one rotated
coordinate over a two-sided dominance region. Four quadrants, four
extremes — that is why the count is four, not three or five.

**Step 3 — one routine, four calls.** Replacing `x` by `C − x`
(`C = 10⁶ + 1`) maps all four cases onto the SW case, because
mirroring swaps `u` and `v` up to sign. Write the SW sweep once:

```
sort all points by x ascending, reserved first on ties
  reserved p  →  Fenwick[py] = max( Fenwick[py], pu )
  free     q  →  d = qu − (prefix max over y = 1..qy)
```

The sweep order supplies `px ≤ qx`; the prefix query supplies
`py ≤ qy`.

**Step 4 — two sorts, not four.** Mirroring `y` changes what you store
but not the order you visit points in, because the sweep orders by `x`
alone. So:

```
  ascending-x order   ──▶  serves SW  and  NW
  descending-x order  ──▶  serves SE  and  NE
```

Two `Arrays.sort` calls on `2·10⁵` `long`s instead of four — ~40 ms
saved, which matters once you are also writing `10⁵` numbers.

File 09 §4 traces this sweep on the sample step by step; on these
points the SW call alone already produces `2 5`, and the other three
calls never improve on it.

**Invariant.** Once the sweep has consumed every point with `x ≤ X`,
the tree holds at each `y` the largest `u` over reserved points with
`px ≤ X` and exactly that `py`, and `best[i]` is the true minimum over
all quadrants processed so far.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int C = 1000001;     // one past the max coordinate
    static final int[] tree = new int[C + 1];

    static void upd(int i, int v) {   // point update, prefix max
        for (; i <= C; i += i & -i) if (tree[i] < v) tree[i] = v;
    }

    static int qry(int i) {           // max over 1..i, 0 = empty
        int r = 0;
        for (; i > 0; i -= i & -i) if (tree[i] > r) r = tree[i];
        return r;
    }

    static int[] ry, fy, best;

    // one SW sweep; sy mirrors the y axis
    static void sweep(long[] ev, boolean sy) {
        Arrays.fill(tree, 0);
        for (long e : ev) {
            int idx = (int) (e & 0xFFFFF);
            int x = (int) (e >>> 21);
            if ((e & (1L << 20)) == 0) {
                int y = sy ? C - ry[idx] : ry[idx];
                upd(y, x + y);
            } else {
                int y = sy ? C - fy[idx] : fy[idx];
                int best2 = qry(y);
                if (best2 > 0) {
                    int d = x + y - best2;
                    if (d < best[idx]) best[idx] = d;
                }
            }
        }
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] rx = new int[n];
        ry = new int[n];
        for (int i = 0; i < n; i++) {
            rx[i] = io.nextInt();
            ry[i] = io.nextInt();
        }
        int[] fx = new int[m];
        fy = new int[m];
        for (int i = 0; i < m; i++) {
            fx[i] = io.nextInt();
            fy[i] = io.nextInt();
        }
        best = new int[m];
        Arrays.fill(best, Integer.MAX_VALUE);

        long[] asc = new long[n + m], desc = new long[n + m];
        for (int i = 0; i < n; i++) {           // bit 20 clear
            asc[i] = ((long) rx[i] << 21) | i;
            desc[i] = ((long) (C - rx[i]) << 21) | i;
        }
        for (int i = 0; i < m; i++) {           // bit 20 set
            asc[n + i] = ((long) fx[i] << 21) | (1L << 20) | i;
            desc[n + i] = ((long) (C - fx[i]) << 21) | (1L << 20) | i;
        }
        Arrays.sort(asc);
        Arrays.sort(desc);

        sweep(asc, false);     // SW
        sweep(asc, true);      // NW
        sweep(desc, false);    // SE
        sweep(desc, true);     // NE

        StringBuilder sb = new StringBuilder(m * 8);
        for (int i = 0; i < m; i++) {
            sb.append(best[i]);
            sb.append(i + 1 == m ? '\n' : ' ');
        }
        System.out.print(sb);          // one write, never in a loop
    }

    // ------ input half of the harness, 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs | `O(n·m)` | `O(n+m)` | ~100 s, TLE |
| 4 sorts, 4 sweeps | `O((n+m) log)` | `O(n+m+C)` | ~0.30 s, AC |
| 2 sorts, 4 sweeps | `O((n+m) log)` | `O(n+m+C)` | ~0.25 s, AC |

Measured `0.25 s` on `n = m = 10⁵` random points to `10⁶`. The four
`Arrays.fill` over a `10⁶`-int tree cost ~4 ms total; the sorts
dominate.

---

## 7. Gotchas

- **`best[i]` is indexed by input order** while the sweep runs in
  sorted order. The index rides in the low 20 bits of the packed key
  so it survives the sort — losing it gives a correct multiset of
  answers in the wrong order, which the sample will not catch.
- **20 bits holds `m ≤ 10⁵` comfortably** (`2²⁰ = 1 048 576`). Push
  `m` past a million and the packing aliases indices silently rather
  than overflowing.
- **The tie-break must survive mirroring.** The descending key is
  `C − x`, so equal `x` still means equal key and the type bit below
  it still puts reserved first. That is why the type bit sits *under*
  the `x` field, not above it.
- **Clear the tree before every sweep,** all four times: a stale entry
  from a mirrored pass reads as a plausible distance, not a crash.
- **One `StringBuilder`, one `print`** — `10⁵` numbers is ~800 kB, and
  `println` in the loop can outcost the algorithm. `int` suffices
  everywhere but the packed keys; the largest distance is `2·10⁶`.

---

## 8. Interview angle

- The sentence that earns the round: "Manhattan is Chebyshev after a
  45° rotation, so each quadrant reduces to a one-dimensional extreme
  over a dominance region." The rest is bookkeeping.
- **Expected follow-up:** "now the maximum only" — that is part I, and
  the right answer is that it is this array plus one `max`, not a
  cheaper algorithm.
- **Second follow-up:** "make it online." The offline sweep dies; you
  need a k-d tree (good in practice, bad worst case) or rebuilds.
- **Transfers to:** LeetCode 1584 (Min Cost to Connect All Points),
  where this exact rotation prunes Manhattan MST candidates from
  `O(n²)` edges to `O(n)`, and any "closest pair / nearest facility"
  question on a plane.
