# 20. Movie Festival Queries

> **CSES 1664** · [Task page](https://cses.fi/problemset/task/1664)
> **Difficulty** ★★★★☆ · **Pattern** Binary lifting over a jump table
> **LeetCode cousin** Minimum Number of Taps to Water a Garden
> (LC 1326) — same greedy jump, but one query instead of `2·10⁵`
> **Harness** FastIO required

---

## 1. The problem

You are given `n` movies, each with a start and an end time. For each
of `q` queries `(a, b)` you arrive at time `a` and leave at time `b`.
Report the maximum number of movies you can watch completely inside
that window, where movies may not overlap (one may end exactly when
the next starts).

**Input.** First line: `n` and `q`. Next `n` lines: `a b`, one movie.
Next `q` lines: `a b`, one query.

**Output.** For each query, one line with the maximum movie count.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| Times `a`, `b` | `1 ≤ a < b ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4 3
2 5
6 10
4 7
9 10
5 9
2 10
7 10

Output
0
2
1
```

Window `[5,9]` contains no movie whole — `(4,7)` starts too early,
`(6,10)` ends too late. Window `[2,10]` fits `(2,5)` then `(6,10)`.
Window `[7,10]` fits only `(9,10)`.

---

## 2. What is really being asked

**This is interval scheduling, asked `2·10⁵` times.** The single-window
version is CSES 1629 Movie Festival: sort by end time, sweep, take a
movie whenever it starts at or after your current free time. That
greedy is provably optimal. Here the twist is that the window moves.

**Nothing about this is a segment tree.** The instinct in this section
is to reach for Fenwick or a segment tree, but the query is not "sum
or min over a range" — it is "how many times can I apply a function
before I pass `b`". A segment tree answers questions about *values*
in a range; this question is about *iterating a map*.

**The right object is a functional graph.** Define one arrow per time
instant: from time `t`, the greedy's next free time is the earliest
end among all movies that start at or after `t`. Every `t` has exactly
one outgoing arrow, so the whole timeline is a forest of paths flowing
rightward into a sink. A query is "walk from `a`, count steps while
you stay ≤ `b`".

**Counting steps fast on a fixed functional graph is binary lifting.**
Precompute where you land after `1, 2, 4, 8, …` jumps and descend the
powers of two greedily. This is the same doubling idea as a sparse
table, applied to a successor pointer instead of to `min`.

---

## 3. Brute force

**The honest first idea.** Answer each query independently: filter the
movies to those with `start ≥ a` and `end ≤ b`, sort them by end time,
run the classic greedy sweep, print the count.

**Cost.** Time `O(q · n log n)`, space `O(n)`.

```
q · n log n = 2·10⁵ × 2·10⁵ × 18 ≈ 7 × 10¹¹ ops
Java ≈ 10⁸ simple ops/s  ⇒  ~7000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** sorting once up front drops the `log n`, but even the
resulting `O(q·n) = 4·10¹⁰` is 400 seconds. Per-query linear work is
dead at these bounds — the answer must be `O(log)` per query.

- `q · n` — one pass over every movie for every query
- `18` — `log₂(2·10⁵)`, the sort factor if you re-sort each time

---

## 4. Optimal approach

Build one jump table over the time axis, then binary-lift on it.

**Step 1 — collapse movies into one arrow per time instant.**

```
time →  2   4   5   6   7   9  10
       [2───5]
           [4─────7]
               [6─────────10]
                         [9─10]

nxt[t] = earliest END over movies with START ≥ t
         (∞ if no such movie exists)

 t    0  1  2  3  4  5  6  7  8  9  10
 nxt  5  5  5  7  7 10 10 10 10 10  ∞
```

**Read it as:** if you are free at time `t`, the best move is the
movie that frees you again soonest, and `nxt[t]` is exactly that
freeing time.

- `∞` — a sink index that maps to itself, so jumps past the end are
  harmless instead of out of bounds
- `nxt` is non-decreasing in `t`, which is what makes the greedy safe

**Step 2 — why the earliest-finisher is optimal.** Exchange argument:
take any valid chain starting at `t` whose first movie ends at `e`.
Since `nxt[t] ≤ e`, swapping that first movie for the earliest
finisher leaves you free no later, so the rest of the chain still
fits. Induct — greedy is never worse.

**Step 3 — double the jumps.**

```
up[0][t] = nxt[t]
up[k][t] = up[k-1][ up[k-1][t] ]        (2^k jumps)

        t ──1 jump──▶ up[0][t]
        t ──2 jumps─▶ up[1][t]
        t ──4 jumps─▶ up[2][t]
        ...
```

**Read it as:** landing after `2^k` jumps is landing after `2^(k-1)`
jumps, twice — so each level is one linear pass over the level below.

- `k` runs `0 … 17` because `2¹⁸ = 262144 > 2·10⁵ ≥ any answer
- building all levels costs `18 × 10⁶ = 1.8·10⁷` array reads

**Step 4 — answer a query by descending the powers.** Start at `t = a`
with `ans = 0`. For `k = 17 … 0`, if `up[k][t] ≤ b`, take that block:
`ans += 2^k`, `t = up[k][t]`. Because `nxt` only moves time forward,
a landing at ≤ `b` means every intermediate landing was ≤ `b` too,
so the block is entirely legal.

**Trace on query `(2, 10)`** with the table above: `nxt[2] = 5 ≤ 10`
so take it (count 1, now at 5); `nxt[5] = 10 ≤ 10` so take it
(count 2, now at 10); `nxt[10] = ∞` so stop. Answer `2`. ✓

**Invariant.** After processing power `k`, `t` is the earliest time you
can be free having watched exactly `ans` movies inside `[a, b]`.

---

## 5. Java solution

Indexing note: the jump table is indexed by **absolute time**, so it
is 0-indexed over `0 … 10⁶` with index `10⁶ + 1` reserved as the
sink. No compression, no off-by-one between movie ids and array slots.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int MAXT = 1_000_000;  // largest time in input
    static final int SINK = MAXT + 1;   // absorbing "no movie" state
    static final int LOG  = 18;         // 2^18 > 2*10^5 max answer

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // minEnd[s] = smallest end among movies starting at s
        int[] minEnd = new int[MAXT + 2];
        Arrays.fill(minEnd, SINK);
        for (int i = 0; i < n; i++) {
            int a = io.nextInt(), b = io.nextInt();
            if (b < minEnd[a]) minEnd[a] = b;
        }

        int[][] up = new int[LOG][MAXT + 2];
        up[0][SINK] = SINK;             // sink maps to itself
        // suffix min: earliest end over all starts >= t
        for (int t = MAXT; t >= 0; t--)
            up[0][t] = Math.min(minEnd[t], up[0][t + 1]);

        for (int k = 1; k < LOG; k++) {
            int[] lo = up[k - 1], hi = up[k];
            for (int t = 0; t <= SINK; t++) hi[t] = lo[lo[t]];
        }

        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int t = a, ans = 0;
            for (int k = LOG - 1; k >= 0; k--) {
                int nt = up[k][t];
                if (nt <= b) { ans += 1 << k; t = nt; }
            }
            io.println(ans);
        }
        io.flush();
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

Let `T = 10⁶` (the time axis) and `L = 18` (the number of levels).

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Greedy per query | `O(q·n)` | `O(n)` | ~400 s → TLE |
| Sort + prefix trick | `O(q·n)` | `O(n)` | still TLE |
| Binary lifting | `O(T·L + q·L)` | `O(T·L)` | ~0.5 s → AC |

`O(T·L)` space is `18 × 10⁶` ints ≈ **72 MB** — comfortable against
the 512 MB cap, but it is the reason this problem feels heavy.

---

## 7. Gotchas

- **The jump table is over time, not over movies.** Queries give
  arbitrary times, so compressing to movie endpoints forces an extra
  "round `a` up to the next start" lookup. Indexing by raw time is
  simpler and the array still fits.
- **`up[0]` must be a suffix minimum, not a point value.** Writing
  `up[0][t] = minEnd[t]` passes the sample and fails everywhere else:
  from time `3` you can still watch the movie starting at `4`.
- **The sink must map to itself.** If `up[k][SINK]` is left at `0`,
  the doubling pass silently teleports you back to time zero and
  answers explode. Set `up[0][SINK] = SINK` before building.
- **`LOG = 18` is not arbitrary.** The chain can be as long as `n`,
  so you need `2^LOG > 2·10⁵`. `LOG = 17` caps answers at `131071`
  and silently under-reports on adversarial tests.
- **`Arrays.fill(minEnd, SINK)` is mandatory.** Java zero-fills, and
  `0` is the best possible end time — every unused slot would look
  like a free instant movie.
- **FastIO, not `BufferedReader`.** `4·10⁵` input lines plus `2·10⁵`
  output lines is exactly trap 1 and trap 2 from the toolkit.

---

## 8. Interview angle

- **What is probed:** can you recognise that a repeated greedy becomes
  a functional graph, and that "count steps" on a static functional
  graph is binary lifting? Saying "sparse table, but over a successor
  pointer" out loud is the signal they want.
- **The follow-up:** "what if movies are added online?" Binary lifting
  dies — the table is static. The answer is a balanced BST or a
  link-cut tree, or offline processing if all updates are known.
- **Second follow-up:** "what if you wanted the actual movie list?"
  Store the chosen movie id alongside each `up[0]` entry and replay
  the descent, recording ids as you take each block.
- **Transfers to:** LC 1326 (Minimum Taps), LC 45 (Jump Game II) and
  every "minimum number of intervals to cover" problem — all are the
  same greedy; binary lifting is what makes it repeatable.
