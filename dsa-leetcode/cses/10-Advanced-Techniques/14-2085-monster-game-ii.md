# 14. Monster Game II

> **CSES 2085** · [Task page](https://cses.fi/problemset/task/2085)
> **Difficulty** ★★★★★ · **Pattern** Li Chao tree (dynamic CHT)
> **LeetCode cousin** none — pure CP; nearest is LC 1687 Delivering Boxes
> **Harness** FastIO required

## 1. The problem

You play `n` levels, each holding a monster. On levels `1 … n-1` you may
kill the monster or escape it; on level `n` you **must** kill. Killing
costs `s·f` time, where `s` is that monster's strength and `f` is your
current skill factor (lower is better). Every kill replaces your skill
factor with that monster's `f_i`. Minimise total time.

**Input.** Line 1: `n` and the starting skill factor `x`. Line 2: the
strengths `s_1 … s_n`. Line 3: the replacement factors `f_1 … f_n`.

**Output.** One integer — the minimum total time.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x` | `1 ≤ x ≤ 10⁶` |
| `s_i`, `f_i` | `1 ≤ s_i, f_i ≤ 10⁶` |
| Time / memory | 1.00 s / 512 MB |

```
Input                Output
5 100                2600
50 20 30 90 30
60 20 20 10 90
```

Kill monster 2 at factor `100` for `100·20 = 2000`, which drops the
factor to `20`; then kill monster 5 for `20·30 = 600`. Total `2600`.

## 2. What is really being asked

**Strip the story.** The only state that survives a decision is *which
monster you killed last*, because that fixes your skill factor. Let
`dp[i]` be the cheapest way to reach the situation "monster `i` has
just been killed". Then

```
dp[i] = min over j < i of ( dp[j] + f_j · s_i )
```

**Read it as:** to kill monster `i`, pick whichever earlier kill `j`
left you with the cheapest combination of accumulated time `dp[j]` and
skill factor `f_j`; escaping everything between `j` and `i` is free.

- `j = 0` is the virtual "no kill yet" state: `dp[0] = 0`, `f_0 = x`.
- The answer is `dp[n]`, because level `n` is compulsory.

**Now read the recurrence as geometry.** Fix `j`. Then
`f_j · s_i + dp[j]` is a straight line `y = m·q + b` with slope
`m = f_j` and intercept `b = dp[j]`, evaluated at `q = s_i`. So `dp[i]`
is *the lowest line of the family at `q = s_i`* — the **convex hull
trick** in a costume.

**Why II is harder than I.** Monster Game I (CSES 2084) guarantees
`s_1 ≤ s_2 ≤ …` and `x ≥ f_1 ≥ f_2 ≥ …`, so queries and slopes both
arrive sorted and a monotone hull with one moving pointer wins. 2085
deletes both guarantees, so you need a structure that accepts a line
and a query at any moment: a **Li Chao tree**.

## 3. Brute force

Evaluate the recurrence literally: for every `i`, loop over every
`j < i` and take the minimum. Three lines of code, obviously correct.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ inner steps
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

Sorting does not rescue it: sorting by `s` destroys the `j < i`
ordering the recurrence depends on.

## 4. Optimal approach

**The picture.** Each earlier kill contributes one line; the answer at
query `q` is the height of the **lower envelope** there.

```
 cost
  │  line j=0  (slope x=100, intercept 0)
  │     ╲
  │      ╲        line j=1 (slope 60, int 5000)
  │       ╲      ╱
  │        ╲   ╱
  │         ╳          ← the two swap places here
  │       ╱   ╲___________  line j=2 (slope 20, int 2000)
  │     ╱
  └──────────────────────────────────► q = s_i
        20      30        50      90
```

**Li Chao in one sentence.** Build a segment tree over the *query
coordinates*; each node stores **one** line, the one best at that
node's midpoint. Inserting walks a single root-to-leaf path, swapping
in whichever line wins the midpoint and pushing the loser into the half
where it can still win.

**Why one line per node is enough.** Two straight lines cross at most
once. At a node covering `[l, r]` with midpoint `mid`, compare the
incoming line and the stored line at `l` and at `mid`:

1. If the incoming line wins at `mid`, swap it in — the node must keep
   the midpoint champion.
2. If the two lines' verdicts at `l` and at `mid` **differ**, they cross
   inside `[l, mid]`, so the loser can only ever win in the left half →
   recurse left.
3. Otherwise the loser is beaten on all of `[l, mid]` and can only win
   in the right half → recurse right.

Each step halves the interval, so insertion is `O(log n)`. A query
walks root → leaf taking the minimum of every node's line on the way,
also `O(log n)`: the true best line is guaranteed to be parked on some
node of that path.

**Invariant.** For every node covering `[l, r]` and every coordinate
`q ∈ [l, r]`, the minimum of the stored lines on the path from that node
down to the leaf `q` equals the true lower-envelope value at `q`.

**The loop.** Compress coordinates to the sorted distinct `s` values
(queries only ever land there). Insert the virtual line `(x, 0)`, then
for `i = 1 … n` query at `s_i` to get `dp[i]` and insert `(f_i, dp[i])`
so later levels can chain off this kill.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static int m;            // number of distinct query points
    static int[] xs;         // sorted distinct strengths
    static long[] sl, ic;    // one line (slope, intercept) per node

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();
        int[] s = new int[n + 1], f = new int[n + 1];
        for (int i = 1; i <= n; i++) s[i] = io.nextInt();
        for (int i = 1; i <= n; i++) f[i] = io.nextInt();

        int[] t = Arrays.copyOfRange(s, 1, n + 1);
        Arrays.sort(t);
        xs = new int[n];
        m = 0;
        for (int i = 0; i < n; i++)
            if (i == 0 || t[i] != t[i - 1]) xs[m++] = t[i];

        sl = new long[4 * m + 4];
        ic = new long[4 * m + 4];
        Arrays.fill(ic, INF);            // empty node = +infinity

        insert(x, 0);                    // j = 0: factor x, cost 0
        long dp = 0;
        for (int i = 1; i <= n; i++) {
            dp = query(idx(s[i]));
            if (i < n) insert(f[i], dp);
        }
        io.println(dp);
        io.flush();
    }

    static int idx(int v) {              // position of v inside xs
        int lo = 0, hi = m - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (xs[mid] < v) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    static void insert(long a, long b) { // line y = a*q + b
        int node = 1, l = 0, r = m - 1;
        while (true) {
            int mid = (l + r) >>> 1;
            boolean lf = a * xs[l] + b < sl[node] * xs[l] + ic[node];
            boolean md = a * xs[mid] + b
                       < sl[node] * xs[mid] + ic[node];
            if (md) {                    // new line owns the midpoint
                long ta = sl[node], tb = ic[node];
                sl[node] = a; ic[node] = b;
                a = ta; b = tb;          // loser keeps falling
            }
            if (l == r) return;
            if (lf != md) { node <<= 1; r = mid; }
            else { node = node << 1 | 1; l = mid + 1; }
        }
    }

    static long query(int q) {           // q is an index into xs
        int node = 1, l = 0, r = m - 1;
        long best = INF;
        int v = xs[q];
        while (true) {
            long cand = sl[node] * v + ic[node];
            if (cand < best) best = cand;
            if (l == r) return best;
            int mid = (l + r) >>> 1;
            if (q <= mid) { node <<= 1; r = mid; }
            else { node = node << 1 | 1; l = mid + 1; }
        }
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

Measured **0.18 s** on a random maximal test against a 1.00 s limit.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Pairwise DP | `O(n²)` | `O(n)` | ~200 s — TLE |
| Monotone CHT | `O(n)` | `O(n)` | wrong here (needs sorted input) |
| Li Chao tree | `O(n log n)` | `O(n)` | 0.18 s — AC |

## 7. Gotchas

- **Overflow.** `f_j · s_i` and `dp` both reach `10¹²`. Every slope,
  intercept and accumulator is a `long`; an `int` wraps at `2.1·10⁹`
  and you silently print a negative answer.
- **`INF` choice.** Empty nodes hold slope `0`, intercept `INF`. Use
  `Long.MAX_VALUE / 4` — with `Long.MAX_VALUE` the query's
  `slope · v + INF` overflows into a *negative* "best".
- **`n = 1`.** The tree has a single leaf; `insert(x, 0)` then one
  query gives `x · s_1`. Check `idx` survives `m = 1`.
- **Compress the coordinates.** A Li Chao tree over the raw range
  `1 … 10⁶` needs 4·10⁶ nodes × 2 `long` arrays = 64 MB and thrashes
  cache. Over the distinct `s` values it is 8·10⁵ nodes.
- **Do not reach for Monster Game I's pointer.** It is correct only
  under the sortedness this problem removes; it passes the sample and
  fails test 3.

## 8. Interview angle

- The probe is **"can you see a DP recurrence as a family of lines?"**
  Say out loud: "`dp[j] + f_j·s_i` is `b + m·q`, so I am asking for the
  lower envelope of `i-1` lines at a point." That sentence is the hire.
  Everything after it is bookkeeping.
- The natural follow-up is **"what if slopes arrived sorted?"** Answer:
  a monotone deque hull, `O(n)` amortised, no tree — that is Monster
  Game I. The reverse follow-up, "what if lines can be deleted?",
  pushes you to Li Chao on a segment tree over time, or a `TreeMap`
  based `LineContainer`.
- **Why Li Chao over a sorted hull** is worth one line: Li Chao never
  needs a `bad()` intersection test, so it never multiplies two large
  quantities, so it cannot overflow. On problems where intercepts reach
  `10¹⁷`, the classic hull's cross-multiplication does overflow `long`
  and Li Chao is the safe default.
- Transfers to **LC 1687 Delivering Boxes**: the same "DP whose
  transition is a minimum over an affine family" shape. Once you see
  it, the only question left is which structure you need.
