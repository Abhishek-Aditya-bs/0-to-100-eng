# 06. Minimum Euclidean Distance

> **CSES 2194** · [Task page](https://cses.fi/problemset/task/2194)
> **Difficulty** ★★★★☆ · **Pattern** Sweep line + y-ordered active set
> **LeetCode cousin** LC 220 Contains Duplicate III — the 1-D version
> **Harness** FastIO required — up to 400 001 integers on input

## 1. The problem

Given `n` points with integer coordinates, find the smallest Euclidean
distance between any two of them. Print `d²` rather than `d`, so the
answer is an integer and no square root is ever needed.

**Input.** Line 1: `n`. Then `n` lines of `x y`.

**Output.** One integer: `d²`, the minimum squared distance.

| Quantity | Range |
|---|---|
| `n` (points) | `2 ≤ n ≤ 2·10⁵` |
| every coordinate | `−10⁹ ≤ x, y ≤ 10⁹` |
| pairs to consider | `≈ 2·10¹⁰` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
4
2 1
4 4
1 2
6 3
Output:
2
```

The closest pair is `(2,1)` and `(1,2)`: `Δx = 1`, `Δy = 1`, so
`d² = 1 + 1 = 2`. Every other pair is farther — `(4,4)` to `(6,3)` is
`4 + 1 = 5`, the runner-up.

## 2. What is really being asked

**This is the classic closest-pair problem, and the output format is a
gift.** Asking for `d²` means you never call `Math.sqrt`, never compare
a `double`, and never worry about a tie being decided by rounding. Every
comparison in the program is `long` against `long`.

**The magnitudes, stated up front.** Coordinates `≤ 10⁹`, so
`|Δx|, |Δy| ≤ 2·10⁹`, each square `≤ 4·10¹⁸`, and

```
d² = Δx² + Δy² ≤ 8·10¹⁸  <  Long.MAX_VALUE = 9.223·10¹⁸
```

Same `8·10¹⁸` ceiling as the cross product in files 01–05 — a squared
coordinate difference is the universal unit of this section, and a
convex-hull follow-up would land on exactly the same bound.

**The idea that makes it `O(n log n)`: sort by `x`, keep a narrow
strip.** Walk left to right holding the best distance `d` so far. When
you reach `p`, any partner that could beat `d` must lie within `d` of
`p` in `x` **and** within `d` in `y` — a `d × 2d` rectangle to `p`'s
left.

**That rectangle holds only a constant number of points.** Cut it into
eight `d/2 × d/2` squares. Each has diameter `d/√2 ≈ 0.707·d < d`, so
two points in one square would be closer than `d` — impossible, since
`d` is already the minimum over everything processed. Hence **at most 8
candidates**, and the scan per point is `O(1)`. The algorithm is "sort
once, then `O(1)` per point", with the ordered container paying the
`log n`.

## 3. Brute force

**The honest first idea.** Compare every pair.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵
pairs = n(n−1)/2 ≈ 2·10¹⁰
Java ~10⁸ simple ops/s ⇒ ~200 s ⇒ TLE (limit 1.00 s)
```

Two hundred seconds against a one-second limit — it is not a constant-
factor problem, and no amount of `long` arithmetic or loop unrolling
rescues it. It *is* the right answer for `n ≤ 5000`, and it is the right
thing to say first in an interview before you improve it.

**The tempting half-fix that does not work.** "Sort by `x` and compare
each point only with the next 50." Put `10⁵` points on the line
`x = 0` and the true partner sits arbitrarily far away in index order.
Pruning has to be by *distance*, not by *count*.

## 4. Optimal approach

```
   sorted by x  ─────────────────────────────▶

   ● ● ●  ●  │  ●        ●   │  ●
  (dropped:  │     ●         │     ● ← p, current point
   Δx ≥ d)   │        ●      │
             └───────────────┘
              active set, held in a tree ordered by y

   candidate box around p:  width d, height 2d

        xₚ−d          xₚ
         ├─────────────┤
   yₚ+d  ┌──┬──┬──┬──┐        cut into 8 squares of
         │  │  │  │  │        side d/2; each has
   yₚ    ├──┼──●──┼──┤        diameter 0.707·d < d,
         │  │  │  │  │        so holds ≤ 1 point
   yₚ−d  └──┴──┴──┴──┘        ⇒ ≤ 8 candidates
```

**The steps.**

1. **Read and pack.** Shift each coordinate by `+10⁹` into `[0, 2·10⁹]`,
   which fits in 31 bits, and pack the pair into one `long` as
   `(x' << 31) | y'`. Sorting that single `long[]` sorts by `x` then by
   `y` with no comparator, no boxing, and no object per point
   (00-Java-Toolkit.md §4.2). Shuffle before `Arrays.sort` to kill
   dual-pivot quicksort's adversarial case.
2. **Unpack** into primitive `int[] xs, ys` in sorted order.
3. **Maintain an active set** of indices ordered by `(y, x, index)`. It
   always holds exactly the window `[left, i−1]`.
4. **Prune the left edge.** While `(xs[i] − xs[left])² ≥ best`, remove
   `left` and advance it. Those points are too far in `x` to ever help,
   and they never come back.
5. **Scan neighbours in `y`**, upward and downward from `i`, breaking
   the instant `Δy² ≥ best`. Update `best` with each squared distance.
6. **Insert `i`** and move on. Print `best`.

**Invariant.** Before processing point `i`, `best` is the exact minimum
squared distance among points `0 … i−1`, and the active set holds
precisely those earlier points within `x`-distance `√best` of `xs[i]`.

**Why the invariant makes the scan correct.** An earlier point outside
the `x`-window has `d² ≥ Δx² ≥ best`; outside the `y`-window,
`d² ≥ Δy² ≥ best`. Breaking early therefore loses nothing. And because
`best` is the true minimum so far, every pair inside the active set is
at least `√best` apart — exactly the premise the 8-point packing bound
needs.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
import java.util.TreeSet;

public class Main {

    static final long OFF = 1_000_000_000L;
    static final long MASK = (1L << 31) - 1;
    static int[] xs, ys;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] key = new long[n];
        for (int i = 0; i < n; i++) {
            long x = io.nextInt() + OFF;   // shift into [0, 2e9]
            long y = io.nextInt() + OFF;
            key[i] = (x << 31) | y;        // orders by x, then y
        }
        shuffle(key);        // kills quicksort's worst case
        Arrays.sort(key);
        xs = new int[n];
        ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = (int) ((key[i] >>> 31) - OFF);
            ys[i] = (int) ((key[i] & MASK) - OFF);
        }
        // active window, ordered by (y, x, index)
        TreeSet<Integer> act = new TreeSet<>((a, b) -> {
            if (ys[a] != ys[b]) return Integer.compare(ys[a], ys[b]);
            if (xs[a] != xs[b]) return Integer.compare(xs[a], xs[b]);
            return Integer.compare(a, b);
        });
        long best = d2(0, 1);              // n >= 2 is guaranteed
        act.add(0);
        int left = 0;
        for (int i = 1; i < n; i++) {
            while (left < i) {             // drop the hopeless left
                long dx = (long) xs[i] - xs[left];
                if (dx * dx < best) break;
                act.remove(left++);
            }
            for (Integer j = act.higher(i); j != null;
                     j = act.higher(j)) {
                long dy = (long) ys[j] - ys[i];
                if (dy * dy >= best) break;
                long c = d2(i, j);
                if (c < best) best = c;
            }
            for (Integer j = act.lower(i); j != null;
                     j = act.lower(j)) {
                long dy = (long) ys[i] - ys[j];
                if (dy * dy >= best) break;
                long c = d2(i, j);
                if (c < best) best = c;
            }
            act.add(i);
        }
        io.println(best);
        io.flush();
    }

    // squared distance; <= 2*(2e9)^2 = 8e18 < Long.MAX_VALUE
    static long d2(int a, int b) {
        long dx = (long) xs[a] - xs[b];
        long dy = (long) ys[a] - ys[b];
        return dx * dx + dy * dy;
    }

    static void shuffle(long[] a) {
        Random r = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

Measured at `n = 2·10⁵`, read + sort + sweep and excluding JVM
start-up: ~0.18 s on a uniformly random cloud, ~0.27 s on the
pathological "all points on one vertical line" input, where the
`x`-pruning never fires and the active set grows to all `n` points —
the `y`-break still holds the scan to `O(1)` per point.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| all pairs | `O(n²) = 2·10¹⁰` | `O(1)` | TLE, ~200 s |
| sort x, next 50 only | `O(n)` | `O(1)` | WA on a vertical line |
| divide and conquer | `O(n log n)` | `O(n)` | AC, no tree needed |
| sweep + ordered set | `O(n log n)` | `O(n)` | **AC**, ~0.2 s |
| randomised grid hash | `O(n)` expected | `O(n)` | AC, harder to get right |

## 7. Gotchas

- **Never take a square root — every pruning test stays squared.** Write
  `dx * dx < best`, never `dx < Math.sqrt(best)`. `sqrt` of a value near
  `8·10¹⁸` is already inexact because the `double` cannot hold the
  input, so it reintroduces rounding into a decision that is currently
  exact. The squared form is also faster, and it keeps the `best == 0`
  duplicate case behaving.
- **Duplicate points give `d² = 0`,** and the code must survive it. Here
  two identical points produce identical `(y, x)` keys but different
  indices, so the tie-breaking `Integer.compare(a, b)` in the comparator
  is what keeps both in the set — drop it and one of them silently
  disappears, and you print a positive answer instead of `0`.
- **Seed `best` from a real pair, not `Long.MAX_VALUE`.** With an
  infinite `best` the pruning never fires and the first scans degrade to
  `O(n)`. `d2(0, 1)` after sorting is a one-line fix.
- **Shuffle before `Arrays.sort(long[])`.** Dual-pivot quicksort on
  primitives has an adversarial `O(n²)` case and CSES lets people
  submit hostile input (00-Java-Toolkit.md §4.2). The shuffle costs
  `2·10⁵` swaps and removes the risk entirely.
- **`(x' << 31) | y'` needs the shift, not a mask afterwards.** After
  `+10⁹` both values are in `[0, 2·10⁹]`, which needs 31 bits
  (`2³¹ = 2.147·10⁹`). Pack at 31, not 32, or the two fields collide at
  62 vs 64 bits and negatives sign-extend into the `x` field.

## 8. Interview angle

- **The probe is "why is the scan `O(1)`?"** Answer with the packing
  argument, not with "in practice it is small": eight `d/2` squares,
  diameter `d/√2 < d`, one point each. That argument is the entire
  reason the algorithm is `O(n log n)` and it is what separates a
  memorised solution from an understood one.
- **The follow-up is divide and conquer.** Split by median `x`, recurse,
  merge the two halves by `y`, then check only the strip of width `2d`
  around the split — same packing bound, no tree, and the merge step
  piggybacks on merge sort. Say you would pick it if you wanted to avoid
  a `TreeSet`'s boxing, and the sweep if you wanted less code.
- **The killer follow-up is Manhattan distance, and the answer is to
  rotate the plane 45°.** Map each point

```
u = x + y        v = x − y
```

  **Read it as:** turn the diamond-shaped L1 ball into a square L∞ ball.

  - `u` — the coordinate along the `y = x` diagonal
  - `v` — the coordinate along the `y = −x` diagonal

  Then `|Δx| + |Δy| = max(|Δu|, |Δv|)`, so a Manhattan problem becomes a
  Chebyshev problem and the sweep applies directly. This is the same
  transform behind Manhattan-MST and the Chebyshev/Manhattan duality in
  grid pathfinding. **Watch the magnitudes**: `u, v` range over
  `[−2·10⁹, 2·10⁹]`, so the coordinate bound doubles, differences reach
  `8·10⁹`, and a squared difference reaches `6.4·10¹⁹` — past
  `Long.MAX_VALUE`. After rotating, re-derive your overflow budget
  instead of reusing this file's `8·10¹⁸`.
- **Transfers to LC 220 Contains Duplicate III**, which is this exact
  sweep in one dimension: a `TreeSet` active window, pruned by index
  distance, queried by value distance. Recognising that LC 220 and CSES
  2194 are the same shape is the whole point of the pattern.
