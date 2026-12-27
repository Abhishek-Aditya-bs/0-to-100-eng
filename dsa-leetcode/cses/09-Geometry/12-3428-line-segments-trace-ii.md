# 12. Line Segments Trace II

> **CSES 3428** · [Task page](https://cses.fi/problemset/task/3428)
> **Difficulty** ★★★★☆ · **Pattern** Li Chao tree, segment insert
> **LeetCode cousin** 218 The Skyline Problem (same shape, flat lines)
> **Harness** FastIO required

## 1. The problem

`n` segments are drawn on the plane. Endpoints are integral and every
segment has an **integer slope**, so a segment takes an integer `y` at
every integer `x` it spans. For each `x = 0, 1, …, m` report the highest
`y` reached by any segment there, or `-1` if none covers it.

**Input.** Line 1: `n m`. Then `n` lines, each `x1 y1 x2 y2`.
**Output.** `m + 1` integers: the answer at `x = 0, 1, …, m`.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 … 10⁵` |
| `x1`, `x2` | `0 ≤ x1 < x2 ≤ m` |
| `y1`, `y2` | `0 … 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example**

```
4 5
1 1 3 3
1 2 4 2
2 4 5 7
2 8 5 2
```
```
-1 2 8 6 6 7
```

Nothing covers `x = 0`, hence `-1`. At `x = 2` the segments give
`2, 2, 4, 8` → `8`. At `x = 4` only segments 3 and 4 are alive, giving
`6` and `4` → `6`.

## 2. What is really being asked

**Strip the picture away.** A segment from `(x1,y1)` to `(x2,y2)` with
integer slope *is* the linear function `f(x) = a·x + b` restricted to
the window `[x1, x2]`, with `a = (y2−y1)/(x2−x1)` and `b = y1 − a·x1`.
The input is `n` linear functions alive on their own intervals, and the
question is the **upper envelope** of that family, sampled at every
integer point.

**Why the geometry is a costume.** No angle, distance or turn direction
is needed. The one primitive is "which line is higher at this `x`" —
the sign of

```
(a1 − a2)·x + (b1 − b2)
```

**Read it as:** subtract the two lines; ask if the difference is
positive at `x`.

- `a1, a2` — the two slopes; `b1, b2` — the two intercepts

That difference is itself a line, so **two lines swap order at most
once**. That monotone-sign fact is what Li Chao exploits — the same
reasoning the cross product gives you elsewhere in this section.

**Coordinate bound and the magnitude that matters.** With `x ≤ 10⁵` and
`y ≤ 10⁹`: `|a| ≤ 10⁹` (a rise of `10⁹` over a run of `1`), so
`|b| = |y1 − a·x1| ≤ 10⁹ + 10⁹·10⁵ ≈ 10¹⁴`. Evaluating `a·x + b`
reaches `≈ 2·10¹⁴` — five orders past `int`, safe inside `long`
(`9.2·10¹⁸`). Every line value in the code is a `long`.

## 3. Brute force

**The honest first idea.** For each segment walk every integer `x` from
`x1` to `x2`, compute `a·x + b`, keep a running max in `best[0..m]`.

**Cost.** Time `O(n·m)`, space `O(m)`.

```
n = 10⁵ segments, each spanning up to m = 10⁵ points
work = 10⁵ × 10⁵ = 10¹⁰ updates
Java does ~10⁸ simple ops/s ⇒ ~100 s ⇒ TLE (limit 1.00 s)
```

**Read it as:** a segment may be as wide as the whole domain, so the
naive fill is quadratic and dies by two orders of magnitude.

The tempting patch — a difference array — fails: you can *add* over a
range in `O(1)`, but you cannot take a **maximum** that way. Max has no
inverse.

## 4. Optimal approach

Build a **Li Chao tree** over `[0, m]`. Each node owns an interval and
stores **at most one line**: whichever line routed through it is highest
at that node's midpoint.

**The insert rule, in one picture.** At a node `[lo, hi]` with
`mid = (lo+hi)/2`, compare the incoming line `N` to the stored line `S`
at two places only:

```
   value
     ^              N
     |            ／
     |          ／
     |  S ＿＿／＿＿＿＿＿＿＿＿＿
     |      ／
     +---+--------+---------+---> x
        lo       mid        hi

   at lo :  S > N      (verdict L = "S wins")
   at mid:  N > S      (verdict M = "N wins")
   L ≠ M  ⇒  the single crossing lies inside [lo, mid]
          ⇒ keep N here, push S into the LEFT child
```

**Read it as:** the node keeps the midpoint winner; the loser can still
win on exactly one side — the side whose endpoint verdict disagrees
with the midpoint verdict.

- `lo`, `hi`, `mid` — the node's interval and its midpoint
- `L`, `M` — "is the new line higher" at `lo` and at `mid`

If the verdicts agree the loser is dominated on the left half too, so
it can only matter on the right. Either way the loser descends into
exactly **one** child: a full-line insert costs `O(log m)`.

**Restricting a line to a window.** Decompose `[x1, x2]` into the
`O(log m)` **canonical nodes** of the segment tree and run the
full-line insert inside each:

```
domain 0..7, inserting on [2,6]

                [0..7]
              /        \
         [0..3]          [4..7]
         /    \          /     \
    [0..1]  [2..3]* [4..5]*   [6..7]
                                /   \
                           [6..6]*  [7..7]

  * = canonical node; the line is Li-Chao-inserted there
```

A line pushed down from a canonical node stays in that node's subtree,
whose leaves all lie inside `[x1, x2]` — so it never touches an `x`
outside its window.

**Steps.** (1) derive `a`, `b`; (2) walk to the `O(log m)` canonical
nodes of `[x1, x2]`; (3) Li-Chao-insert in each, `O(log m)` apiece;
(4) answer `x` by walking root → leaf `x` and maxing the lines parked on
that path; (5) print `-1` when the path held no line at all.

**Invariant.** For every node `v` and every `x` in `v`'s interval, the
true max over all lines routed into `v`'s subtree equals
`max(line(v) at x, same quantity for the child containing x)`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {
    static final long NEG = Long.MIN_VALUE / 4;
    static int M;
    static long[] la, lb;
    static boolean[] has;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        M = io.nextInt();
        int sz = 4 * (M + 1);
        la = new long[sz];
        lb = new long[sz];
        has = new boolean[sz];
        for (int i = 0; i < n; i++) {
            int x1 = io.nextInt(), y1 = io.nextInt();
            int x2 = io.nextInt(), y2 = io.nextInt();
            long a = (y2 - y1) / (x2 - x1);   // slope is integral
            long b = y1 - a * x1;             // |b| can hit 1e14
            addSeg(1, 0, M, x1, x2, a, b);
        }
        for (int x = 0; x <= M; x++) {
            long v = query(x);
            io.print(v == NEG ? -1L : v);
            io.print(x == M ? "\n" : " ");
        }
        io.flush();
    }

    static long at(int v, long x) { return la[v] * x + lb[v]; }

    // Li Chao: push a full line down ONE root-to-leaf path.
    static void addLine(int v, int lo, int hi, long a, long b) {
        while (true) {
            if (!has[v]) {
                has[v] = true; la[v] = a; lb[v] = b; return;
            }
            int mid = (lo + hi) >>> 1;
            boolean bl = a * lo + b > at(v, lo);
            boolean bm = a * mid + b > at(v, mid);
            if (bm) {                    // new line owns the middle
                long ta = la[v], tb = lb[v];
                la[v] = a; lb[v] = b; a = ta; b = tb;
            }
            if (lo == hi) return;
            if (bl != bm) { v = 2 * v; hi = mid; }
            else { v = 2 * v + 1; lo = mid + 1; }
        }
    }

    // Restrict the line to [l,r] via canonical decomposition.
    static void addSeg(int v, int lo, int hi, int l, int r,
                       long a, long b) {
        if (r < lo || hi < l) return;
        if (l <= lo && hi <= r) { addLine(v, lo, hi, a, b); return; }
        int mid = (lo + hi) >>> 1;
        addSeg(2 * v, lo, mid, l, r, a, b);
        addSeg(2 * v + 1, mid + 1, hi, l, r, a, b);
    }

    static long query(int x) {
        int v = 1, lo = 0, hi = M;
        long best = NEG;
        while (true) {
            if (has[v]) {
                long t = at(v, x);
                if (t > best) best = t;
            }
            if (lo == hi) return best;
            int mid = (lo + hi) >>> 1;
            if (x <= mid) { v = 2 * v; hi = mid; }
            else { v = 2 * v + 1; lo = mid + 1; }
        }
    }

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

        void print(Object o) { sb.append(o); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Fill every covered x | `O(n·m)` | `O(m)` | `10¹⁰` ops → TLE |
| Li Chao + seg insert | `O((n+m)·log²m)` | `O(m)` | `~3·10⁷` → 0.14 s |

The `log²` is inserts only (`O(log m)` canonical nodes × `O(log m)`
push-down). Each of the `m + 1` answers is one root-to-leaf walk.

## 7. Gotchas

- **`b` overflows `int`.** `b = y1 − a·x1` reaches `10¹⁴`. `long` for
  `a` and `b` is not optional — `int` wraps silently, and only on the
  large-slope tests.
- **Never a `double` slope.** Integer slopes are guaranteed here, so
  the division is exact. Adapting this to arbitrary endpoints means
  comparing `(a1−a2)·x` with `b2−b1` by `long` cross-multiplication;
  a `double` slope loses the tie at 15 significant digits.
- **`-1` is a print-time sentinel, not a value.** Real `y` is
  non-negative, so `-1` cannot collide — but keep `Long.MIN_VALUE/4`
  internally so the code survives a variant with negative `y`.
- **Zero-length segments cannot appear** (`x1 < x2` strictly): the only
  reason `(x2 - x1)` is a safe divisor. A degenerate point or vertical
  segment divides by zero; guard it if you reuse this.
- **One flushed buffer** — `m + 1` can be `100001` numbers, and a
  `println` per value is toolkit trap 2. **Size nodes `4·(m+1)`**;
  `2·(m+1)` overflows the index on non-power-of-two domains.

## 8. Interview angle

- The probe is **maximum of linear functions at a point**. Say *upper
  envelope* and *convex hull trick* out loud; Li Chao is the variant
  that needs no slope sorting and tolerates arbitrary insertion order —
  exactly why it wins here.
- Follow-up: **"what if lines arrive sorted by slope?"** → a monotone
  deque holds the hull, inserts drop to amortised `O(1)`. Then **"what
  if lines are deleted too?"** → Li Chao over a segment tree on *time*,
  the offline-dynamic-connectivity trick.
- Transfers to LeetCode 218 (*The Skyline Problem*) — this problem with
  all slopes zero — and to every `dp[i] = max_j(m_j·x_i + c_j)` DP.
- On precision, the winning line is "I never compute a slope as a
  `double`; every comparison is an integer sign test."
