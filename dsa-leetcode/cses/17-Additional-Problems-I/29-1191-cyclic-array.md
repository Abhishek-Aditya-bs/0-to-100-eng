# 29. Cyclic Array

> **CSES 1191** · [Task page](https://cses.fi/problemset/task/1191)
> **Difficulty** ★★★★☆ · **Pattern** Doubling + binary lifting on jumps
> **LeetCode cousin** Minimum Number of Taps to Water a Garden (1326)
> **Harness** FastIO required

---

## 1. The problem

A **cyclic** array of `n` values: position `n` and position `1` are
neighbours. Cut it into contiguous (wrap-around allowed) subarrays so
that **every subarray sums to at most `k`**. Print the minimum number
of subarrays. At least one valid cut always exists.

**Input** — line 1: `n` and `k`. Line 2: `x₁ … xₙ`.

**Output** — one integer: the minimum number of subarrays.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `k` | `1 ≤ k ≤ 10¹⁸` |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
8 5                      3
2 2 2 1 3 1 2 1
```

Cut into `[2,2,1]`, `[3,1]`, `[2,1,2]` — sums `5`, `4`, `5`. The last
piece wraps from position 7 round to position 1. Total sum is `14` and
`⌈14/5⌉ = 3`, so three is also clearly a floor here.

---

## 2. What is really being asked

**Classification first.** Two familiar techniques, composed. The inner
loop is a **two-pointer maximal-reach greedy**, the habit from
[11 — Sliding Window Problems](../11-Sliding-Window-Problems/). The
outer loop is **binary lifting on a successor graph** — the same
`up[b][v]` table as *Company Queries I* in
[06 — Tree Algorithms](../06-Tree-Algorithms/) and *Planets Queries* in
[04 — Graph Algorithms](../04-Graph-Algorithms/). Neither alone is
enough; the problem is the composition.

**Greedy is right once the first cut is fixed.** Every `xᵢ ≥ 1`, so
prefix sums are strictly increasing. Suppose the first subarray starts
at position `s`. Then taking that subarray **as long as possible** is
never worse: any solution whose first piece stops earlier can be
rewritten by pushing its boundary right, which only shrinks the second
piece. Induct and the whole greedy is optimal *for that `s`*.

**And the cycle only costs you a loop over `s`.** Any valid partition
has *some* boundary; call the position just after it `s`. Then the
greedy from `s` uses at most as many pieces as that partition. So

```
answer = min over s in 0…n−1 of greedy(s)
```

**Two structural moves finish it.** Lay the array out **twice**, so a
wrap-around block becomes an ordinary block, and precompute
`nxt[i]` = the far end of the maximal block starting at `i`. Now
`greedy(s)` is "how many `nxt` hops from `s` reach index `s + n`", and
counting hops in a fixed successor graph is exactly what binary lifting
does in `O(log n)`.

---

## 3. Brute force

The honest first idea, and it is already the right *algorithm*: for
each of the `n` start positions, run the two-pointer greedy across the
doubled array and count blocks. Take the minimum.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n            = 2·10⁵
starts × walk = 2·10⁵ × 2·10⁵ = 4·10¹⁰ steps
Java ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Why the obvious repair does not work.** You cannot just try one clever
start. "Start right after the largest element" fails on
`x = [3,1,3,1], k = 4`, and "start at the position minimising the first
block" fails just as easily — the number of pieces is a global
property of where every boundary lands, not of the first one. The
`min` over all `n` starts is genuinely needed; what has to go is the
`O(n)` *per* start.

---

## 4. Optimal approach

### 4.1 The jump table, on the sample

Lay `x` out twice and take prefix sums `pre[i] = x₀ + … + x_{i−1}`.
Then `nxt[i]` is the largest `j` with `pre[j] − pre[i] ≤ k`, found by a
single two-pointer sweep because `nxt` is non-decreasing in `i`.

```
index i    0  1  2  3  4  5  6  7 │ 8  9 10 11 …
x[i]       2  2  2  1  3  1  2  1 │ 2  2  2  1 …
pre[i]   0  2  4  6  7 10 11 13 14 16 18 20 21 …

nxt:  0→2   1→4   2→4   3→6   4→6   5→8   6→9   7→10

start s = 1, target = 1 + 8 = 9
    1 ──→ 4 ──→ 6 ──→ 9
   [2 2 1]  [3 1]  [2 1 2]          3 blocks
```

**Read it as:** `nxt[1] = 4` because `x₁ + x₂ + x₃ = 5 ≤ k` but adding
`x₄ = 3` would overshoot. Three hops carry index `1` to index `9`,
which is one full lap, so the cycle is covered by three subarrays.

- `pre` — prefix sums of the **doubled** array, so a wrapping block is
  just an ordinary interval
- `target = s + n` — reaching or passing it means one full lap done

### 4.2 Counting hops without taking them

`nxt` is a functional graph: every index has exactly one out-edge, and
it always moves strictly right (`nxt[i] ≥ i+1`, because a single
element never exceeds `k`). Build the doubling table

```
up[0][i] = nxt[i]
up[b][i] = up[b−1][ up[b−1][i] ]
```

**Read it as:** `up[b][i]` is where you land after exactly `2ᵇ` hops
from `i`. Squaring the table each level is the same trick as binary
exponentiation in [00 — Java Toolkit](../00-Java-Toolkit.md) §6.

To count hops from `s`, walk the bits from high to low and take a jump
only while it stays **strictly short** of the target:

```
cur = s, cnt = 0
for b = LOG−1 … 0:
    if up[b][cur] < target:  cur = up[b][cur];  cnt += 2ᵇ
answer(s) = cnt + 1
```

**Invariant.** After processing bit `b`, `cur` is the furthest index
reachable from `s` in fewer than `2ᵇ` more hops while still short of
`target`; `cnt` is exactly the number of hops used to get there. The
final `+1` is the one hop that crosses the finish line.

`LOG = 18` because `2¹⁸ = 262144 > 2·10⁵ ≥ n`, and the answer can never
exceed `n`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int LOG = 18;               // 2^18 > 2*10^5

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long k = io.nextLong();
        int m = 2 * n;                   // the array, laid out twice
        long[] pre = new long[m + 1];
        int[] x = new int[n];
        for (int i = 0; i < n; i++) x[i] = io.nextInt();
        for (int i = 0; i < m; i++) pre[i + 1] = pre[i] + x[i % n];

        // nxt[i] = furthest end of a block that starts at i
        int[] up = new int[LOG * (m + 1)];
        int j = 0;
        for (int i = 0; i <= m; i++) {
            if (j < i) j = i;
            while (j < m && pre[j + 1] - pre[i] <= k) j++;
            up[i] = j;                   // level 0 is up[0..m]
        }
        for (int b = 1; b < LOG; b++) {
            int cur = b * (m + 1), prev = cur - (m + 1);
            for (int i = 0; i <= m; i++)
                up[cur + i] = up[prev + up[prev + i]];
        }

        int best = Integer.MAX_VALUE;
        for (int s = 0; s < n; s++) {
            int target = s + n, cur = s, cnt = 0;
            for (int b = LOG - 1; b >= 0; b--) {
                int to = up[b * (m + 1) + cur];
                if (to < target) { cur = to; cnt += 1 << b; }
            }
            if (cnt + 1 < best) best = cnt + 1;
        }
        io.println(best);
        io.flush();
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

        int nextInt() throws IOException { return (int) nextLong(); }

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

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Greedy from every start | `O(n²)` | `O(n)` | ~400 s — TLE |
| Doubling + binary lifting | `O(n log n)` | `O(n log n)` | ~10⁷ ops — instant |

Memory is the thing to check before you write it: `18 · (4·10⁵ + 1)`
ints is about `29 MB`, comfortably inside `512 MB`. Storing the table
as `int[LOG][m+1]` instead of one flat array costs the same bytes plus
18 object headers — either is fine, the flat one is friendlier to the
cache.

---

## 7. Gotchas

- **Prefix sums are `long`.** `2n · max(xᵢ) = 4·10⁵ · 10⁹ = 4·10¹⁴`,
  two hundred thousand times past `Integer.MAX_VALUE` (trap 3 in
  [00 — Java Toolkit](../00-Java-Toolkit.md)). `k` itself is `10¹⁸`
  and must be read with `nextLong`.
- **`nxt[i] ≥ i + 1` is load-bearing.** It holds only because the
  statement promises no single value exceeds `k`. Without that promise
  the jump table has self-loops and the lifting loop never terminates.
- **The comparison is `up[b][cur] < target`, strictly.** Using `≤`
  counts one hop too few when a block ends exactly on the lap boundary
  — which is precisely the sample, where `6 → 9` lands on `target = 9`.
- **Do not build the table lazily per start.** The `up` table is built
  once for the whole doubled array; rebuilding per `s` reintroduces the
  `O(n²)`.
- **`m + 1` entries, not `m`.** Index `m = 2n` is a legal `cur` and its
  self-loop `nxt[m] = m` is what stops a jump from running off the end.
- **Try `n = 1`.** One element, one block, answer `1`. The loop over
  `s` runs once and `target = 1`, so no hop is taken and the `+1` is
  the whole answer.

---

## 8. Interview angle

- **What is probed:** whether you know that "cyclic" is almost never a
  new problem — it is the linear problem on a doubled array. Say that
  in the first thirty seconds and the rest is technique.
- **The follow-up they ask next:** *"why is trying all `n` starts
  necessary?"* Because the optimal partition has a boundary somewhere,
  and greedy from that boundary matches it. Then they will push:
  *"can you avoid the `n` starts?"* — you can, by noting the answer
  varies by at most one across starts, but binary lifting is the answer
  that always fits in the time limit and is easier to defend.
- **Second follow-up:** *"values may be negative."* Everything breaks:
  prefix sums stop being monotone, greedy stops being optimal, and the
  jump table is meaningless. Naming that failure is the point.
- **Transfer:** binary lifting on a `nxt` pointer is the same gadget as
  LCA by jump pointers, and as Minimum Number of Taps to Water a Garden
  (1326) / Jump Game II (45) once those are asked for `10⁵` repeated
  queries instead of one.
