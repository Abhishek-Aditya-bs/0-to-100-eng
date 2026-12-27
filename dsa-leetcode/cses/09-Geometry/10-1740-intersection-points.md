# 10. Intersection Points

> **CSES 1740** · [Task page](https://cses.fi/problemset/task/1740)
> **Difficulty** ★★★★☆ · **Pattern** Sweep line + Fenwick tree
> **LeetCode cousin** Count of Smaller Numbers After Self (LC 315) —
> the same "BIT over coordinates while a pointer sweeps" skeleton
> **Harness** FastIO required

---

## 1. The problem

You are given `n` line segments, each **horizontal or vertical**. Count
how many points lie on two segments at once. Two guarantees make this
tractable: parallel segments never touch each other, and no crossing
ever lands on a segment's endpoint.

**Input.** First line `n`; then `n` lines `x1 y1 x2 y2`, the two
endpoints of a segment.
**Output.** One integer — the number of intersection points.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| coordinates | `-10⁶ ≤ x1 ≤ x2 ≤ 10⁶`, same for `y` |
| Guarantees | `(x1,y1) ≠ (x2,y2)`; no parallel touching; |
| | no endpoint is an intersection |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
3
2 3 7 3
3 1 3 5
6 2 6 6

Output
2
```

The horizontal segment runs along `y = 3` from `x = 2` to `x = 7`. Both
vertical segments — at `x = 3` spanning `y ∈ [1,5]`, and at `x = 6`
spanning `y ∈ [2,6]` — cross it, giving `2`. The two verticals are
parallel, so by the guarantee they cannot meet each other.

---

## 2. What is really being asked

**Every intersection is one horizontal meeting one vertical.** Parallel
segments are promised never to touch, so the only crossings are H–V,
and an H–V crossing is a purely combinatorial condition — no geometry
predicate, no cross product:

```
H = (yH, xL, xR)   V = (xV, yB, yT)
they cross  ⇔  xL ≤ xV ≤ xR   and   yB ≤ yH ≤ yT
```

**Read it as:** the vertical's `x` must fall inside the horizontal's
`x`-span, and the horizontal's `y` must fall inside the vertical's
`y`-span. Two independent interval containments.

**That shape is a sweep.** Move a vertical scan line left to right. A
horizontal segment is "alive" exactly while the scan line is inside
`[xL, xR]`. When the scan line reaches a vertical segment at `xV`, the
crossings it makes are precisely the **alive horizontals whose `y` lies
in `[yB, yT]`** — a range-count over a dynamic set of `y` values.

**"Dynamic set, count in a range" is a Fenwick tree.** Coordinates are
small (`|y| ≤ 10⁶`, so only `2·10⁶+1` distinct slots), so the BIT can
be indexed by the raw shifted `y` with no compression at all.

---

## 3. Brute force

**The honest first idea: test every pair.** For each horizontal and
each vertical, check the two interval containments above.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 10⁵, split evenly ⇒ 5·10⁴ × 5·10⁴ = 2.5·10⁹ pair tests
Java does ~10⁸ simple ops/s  ⇒  ~25 s  ⇒  TLE (limit 1.00 s)
```

Note that `2.5·10⁹` is also the largest possible **answer** — every pair
could cross. That is the first hint that the accumulator must be a
`long`, since `Integer.MAX_VALUE` is `2.147·10⁹`.

---

## 4. Optimal approach

**The sweep, drawn on the sample.**

```
 y
 6 │         ┊
 5 │   ┊     ┊
 4 │   ┊     ┊
 3 │ ──┼─────┼──
 2 │   ┊     ┊
 1 │   ┊
   └──────────────▶ x
     2 3     6 7

 sweep x ──▶   the BIT holds the y of every live horizontal
   x=2   add y=3           BIT = {3}
   x=3   count y in [1,5]  → 1      running total 1
   x=6   count y in [2,6]  → 1      running total 2
   x=7   del y=3           BIT = {}
```

**The steps.**

1. Classify each segment: `y1 == y2` means horizontal, otherwise
   vertical. The constraints already give `x1 ≤ x2` and `y1 ≤ y2`, so
   no normalising is needed.
2. Emit events. A horizontal makes two — `ADD` at `xL` and `DEL` at
   `xR`. A vertical makes one — `QUERY` at `xV`.
3. Sort the events by `x`, breaking ties `ADD < QUERY < DEL`.
4. Sweep. `ADD`/`DEL` are `+1`/`−1` at BIT index `y + 10⁶ + 1`;
   `QUERY` is `prefix(yT) − prefix(yB − 1)` added to a `long` total.

**Invariant.** When the sweep sits at coordinate `x`, the Fenwick tree
contains exactly one `+1` at `y` for every horizontal segment whose
`x`-span contains `x`, and nothing else.

**Why the tie order barely matters here.** `ADD < QUERY < DEL` is the
convention that counts a vertical touching a horizontal's endpoint.
The statement promises that case never occurs, so any order is
correct — but pick the convention and say why, because the follow-up
question ("what if endpoints could touch?") is about exactly this.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static final int OFF = 1_000_000;      // shift y into [0, 2e6]
    static final int SZ = 2_000_002;       // BIT is 1-indexed
    static final int[] bit = new int[SZ];

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] key = new int[n];            // H: y   V: x
        int[] lo = new int[n];             // H: xL  V: yB
        int[] hi = new int[n];             // H: xR  V: yT
        long[] ev = new long[2 * n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            int x1 = io.nextInt(), y1 = io.nextInt();
            int x2 = io.nextInt(), y2 = io.nextInt();
            if (y1 == y2) {                       // horizontal
                key[i] = y1; lo[i] = x1; hi[i] = x2;
                ev[m++] = pack(x1, 0, i);         // ADD
                ev[m++] = pack(x2, 2, i);         // DEL
            } else {                              // vertical
                key[i] = x1; lo[i] = y1; hi[i] = y2;
                ev[m++] = pack(x1, 1, i);         // QUERY
            }
        }
        ev = Arrays.copyOf(ev, m);
        shuffle(ev);                       // anti-quicksort (trap 4)
        Arrays.sort(ev);

        long ans = 0;                      // can reach 2.5e9
        for (int e = 0; e < m; e++) {
            int type = (int) ((ev[e] >>> 18) & 3);
            int i = (int) (ev[e] & 0x3FFFF);
            if (type == 0) upd(key[i] + OFF + 1, 1);
            else if (type == 2) upd(key[i] + OFF + 1, -1);
            else ans += qry(hi[i] + OFF + 1) - qry(lo[i] + OFF);
        }
        io.println(ans);
        io.flush();
    }

    // x in bits 20+, type in bits 18-19, index in bits 0-17
    static long pack(int x, int type, int i) {
        return ((long) (x + OFF) << 20) | ((long) type << 18) | i;
    }

    static void upd(int i, int v) {
        for (; i < SZ; i += i & -i) bit[i] += v;
    }

    static int qry(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    static void shuffle(long[] a) {
        Random rnd = new Random(987654321L);
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All H×V pairs | `O(n²)` | `O(n)` | `2.5·10⁹` — ~25 s, TLE |
| Sweep + Fenwick | `O(n log C)` | `O(n + C)` | `≈ 4·10⁶` ops — passes |

`C = 2·10⁶+1` is the coordinate range. The BIT is a single
`int[2_000_002]` — 8 MB against a 512 MB limit — so no coordinate
compression is needed, which removes an entire sorting pass and the
bugs that come with it.

---

## 7. Gotchas

- **The answer needs a `long`.** `5·10⁴` horizontals crossing `5·10⁴`
  verticals is `2.5·10⁹`, and `Integer.MAX_VALUE` is `2.147·10⁹`. The
  overflow is real, not theoretical, and it wraps to a negative number.
- **Shift the coordinates before indexing.** `y` is negative half the
  time; the BIT index is `y + 10⁶ + 1`, and the `+1` is because a
  Fenwick tree cannot hold index `0` (its `i & -i` loop would not
  terminate).
- **`qry(lo + OFF)`, not `qry(lo + OFF + 1)`.** The range count is
  `prefix(hi) − prefix(lo − 1)`; writing the shift twice the same way
  is the classic off-by-one that costs exactly the boundary segments.
- **Tie-break the events.** Sort `ADD` before `QUERY` before `DEL` at
  equal `x`. The guarantee that no endpoint is an intersection makes it
  moot on the real tests, but only that guarantee.
- **Zero-length segments cannot appear** — `(x1,y1) ≠ (x2,y2)` — so
  every segment is unambiguously horizontal or vertical. Without that,
  a single point is both, and it must be classified once, not twice.
- **No `TreeMap`, no `HashMap`** for the live set. `2·10⁵` boxed
  operations in the sweep is toolkit trap 6 and costs an order of
  magnitude. A raw `int[]` BIT is the whole point.

---

## 8. Interview angle

- **The interviewer's real question is "what is the live set?"** Name
  it out loud: a multiset of `y` values, supporting insert, delete and
  range-count. Once you have said that, "Fenwick tree" is forced, and
  the rest is bookkeeping.
- **The first follow-up is general segments.** Arbitrary orientations
  need Bentley–Ottmann, `O((n + k) log n)` with an event queue plus a
  status BST ordered along the sweep line. Know the name and the
  complexity; nobody expects you to code it in 45 minutes.
- **The second follow-up is "report them, not count them."** Counting
  is `O(n log n)`; listing is `Ω(k)` with `k` up to `2.5·10⁹`, so the
  answer is that the output itself becomes the bottleneck.
- **Transfers to LC 315 / LC 493** (BIT over values while sweeping),
  and to the rectangle-union and skyline family, which is the same
  event sort with a different accumulator.
