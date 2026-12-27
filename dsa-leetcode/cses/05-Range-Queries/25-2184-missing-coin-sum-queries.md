# 25. Missing Coin Sum Queries

> **CSES 2184** · [Task page](https://cses.fi/problemset/task/2184)
> **Difficulty** ★★★★★ · **Pattern** Greedy doubling + value-axis
> persistent tree
> **LeetCode cousin** Patching Array (LC 330) — the same reach
> greedy, run once on the whole array
> **Harness** FastIO required

---

## 1. The problem

You are given `n` coins. For each of `q` queries `(a, b)` you may use
only coins `a … b` (each at most once) and must report the smallest
positive sum that **cannot** be formed from them.

**Input.** First line: `n` and `q`. Second line: the `n` coin values.
Then `q` lines, each a pair `a b`.

**Output.** One line per query with the smallest unreachable sum.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| Coin value `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Range | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
2 9 1 2 7
2 4
4 4
1 5

Output
4
1
6
```

Coins `9 1 2` make `1,2,3,9,10,11,12` — so `4` is missing. Coin `2`
alone cannot make `1`. All five coins make `1 … 5` but not `6`,
because the next coin after `1,2,2` is `7`.

---

## 2. What is really being asked

**Strip the coins away and this is CSES 1620 (Missing Coin Sum),
asked `2·10⁵` times on sliding sub-multisets.** The single-array
answer is a three-line greedy: sort, keep `reach` = the largest value
such that every sum `1 … reach` is formable, and fold in each coin
`c ≤ reach + 1` by setting `reach += c`. The first coin that exceeds
`reach + 1` proves `reach + 1` is unreachable.

**The greedy needs sorted order, and every query has a different
sorted order.** You cannot pre-sort once. That is the difficulty: the
algorithm is easy, and making it answer range queries is not.

**Rewrite the greedy so it stops asking for "the next coin".** Instead
of stepping coin by coin, step in *batches*: given the current
`reach`, fold in **all** coins in `[a,b]` whose value is `≤ reach+1`
at once. That is exactly the same computation — sorted order would
have processed them in increasing order, and each was `≤ reach+1` at
its turn because `reach` only grows.

**Now the only primitive you need is "sum of coins in index range
`[a,b]` with value `≤ V`".** That is a two-dimensional query — a
range on the *index* axis, a threshold on the *value* axis. A Fenwick
tree cannot do it; a merge-sort tree can in `O(log² n)`; a persistent
segment tree over the value axis does it in one `O(log n)` descent,
reusing the exact structure from problem 24.

---

## 3. Brute force

**The honest first idea.** For each query, copy out coins `a … b`,
sort them, run the reach greedy, print `reach + 1`.

**Cost.** Time `O(q · n log n)`, space `O(n)`.

```
q · n log n = 2·10⁵ × 2·10⁵ × 18 ≈ 7 × 10¹¹ ops
Java ≈ 10⁸ simple ops/s  ⇒  ~7000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the sort dominates, and even dropping it to a linear
scan per query leaves `4·10¹⁰` — still 400 seconds. Anything that
touches every coin of the range, per query, is dead.

- `18` — `log₂(2·10⁵)`, the per-query sort factor
- a merge-sort tree is the honest *first working* answer at
  `O(q log³ n) ≈ 45 × 324 × 2·10⁵ = 3·10⁹` — correct but too slow in
  Java; it is the structure to name and then improve on

---

## 4. Optimal approach

**Step 1 — the batched reach greedy.**

```
reach = 0          // every sum 1 … reach is already formable
loop:
    s = sum of coins in [a,b] with value ≤ reach + 1
    if s == reach:  answer = reach + 1,  stop
    reach = s
```

**Read it as:** fold in every coin small enough to extend the
contiguous run in one go; when a whole round adds nothing new, the
gap at `reach + 1` is real.

- `reach` — the largest `R` with all of `1 … R` formable
- `s == reach` means no coin has value in `(reach_prev+1, reach+1]`

**Step 2 — why the loop is short.** When round `k+1` adds anything,
every coin it adds has value `> reach_{k−1} + 1`:

```
r₀ = 0,  and whenever r grows:
      r_{k+1}  ≥  r_k + r_{k−1} + 2
⇒ (r_k + 2) grows at least as fast as Fibonacci
⇒ r passes 10⁹ within ~43 rounds, and the total sum
  2·10⁵ · 10⁹ = 2·10¹⁴ within ~45
```

**Read it as:** each round adds at least the previous round's total,
so `reach` grows Fibonacci-fast and the loop runs a logarithmic
number of times, not a linear one.

**Step 3 — the two-axis query.** Compress the coin values to a sorted
distinct list `vals[1…m]`, then build one persistent segment tree
*version per prefix of the array*, over the **value** axis, storing
the sum of the coins in each value bucket.

```
coins   i :  1   2   3   4   5
        x :  2   9   1   2   7

value axis (sorted distinct):   1    2    7    9
                             vals[1] [2]  [3]  [4]

version i = coins x₁ … xᵢ inserted into the value axis
version 0 = the empty tree (node 0)

coins 2..4  =  version 4  minus  version 1
            =  {2,9,1,2} minus {2}  =  {9,1,2}   ✓
```

**Step 4 — one descent answers the threshold query.** Walk `root_b`
and `root_{a−1}` down the value axis together and subtract:

```
want: sum of values ≤ V = 2, over versions (1, 4]

 range [1..4]   mid=2, vals[2]=2 ≤ V
                ⇒ take the WHOLE left half:
                    res += sum[lc[b]] − sum[lc[a]]
                ⇒ go right,  range [3..4]

 range [3..4]   mid=3, vals[3]=7 > V
                ⇒ go left,   range [3..3]

 range [3..3]   vals[3]=7 > V  ⇒ add nothing

 res = (1+2+2) − (2) = 3
```

**Read it as:** the descent is a binary search on the value axis, and
because the two versions have identical shape you can subtract their
node sums pointwise as you go — no second traversal.

- `lc[v]`, `rc[v]` — the children of node `v` in the node pool
- version `a−1` may be node `0`; `lc[0] = rc[0] = 0` and `sum[0] = 0`,
  so the sentinel subtracts nothing

**Step 5 — costs.** Building is `n` persistent inserts of `⌈log₂ m⌉+1`
nodes each. Each query runs `≈45` rounds × one `18`-step descent.

**Invariant.** After every round, `reach` is exactly the largest `R`
such that every sum `1 … R` is formable from the coins of `[a,b]`.

---

## 5. Java solution

Indexing note: **coins are 1-indexed** (`x[1…n]`, so `roots[a−1]` is
safe at `a = 1` because `roots[0] = 0`), **the value axis is
1-indexed** (`vals[1…m]`), and **node `0` is the null sentinel** of
the pool. Mixing any of these up produces a plausible-looking wrong
answer rather than a crash.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int[] lc, rc, vals;   // vals is 1-indexed, ascending
    static long[] sum;
    static int cnt = 0;          // node 0 = null sentinel

    // persistent point-add; returns the next version's root
    static int insert(int prev, int l, int r, int p, long w) {
        int v = ++cnt;
        sum[v] = sum[prev] + w;
        if (l == r) return v;
        int m = (l + r) >>> 1;
        if (p <= m) {
            rc[v] = rc[prev];
            lc[v] = insert(lc[prev], l, m, p, w);
        } else {
            lc[v] = lc[prev];
            rc[v] = insert(rc[prev], m + 1, r, p, w);
        }
        return v;
    }

    // sum of coins with value <= cap over versions (va, vb]
    static long atMost(int vb, int va, int m, long cap) {
        long res = 0;
        int lo = 1, hi = m;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (vals[mid] <= cap) {       // whole left half fits
                res += sum[lc[vb]] - sum[lc[va]];
                vb = rc[vb]; va = rc[va];
                lo = mid + 1;
            } else {
                vb = lc[vb]; va = lc[va];
                hi = mid;
            }
        }
        if (vals[lo] <= cap) res += sum[vb] - sum[va];
        return res;
    }

    static int lower(int m, int key) {    // first vals[i] >= key
        int lo = 1, hi = m;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (vals[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    static void sortSafe(int[] a) {       // toolkit trap 4
        Random rnd = new Random(987654321L);
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] x = new int[n + 1];
        int[] s = new int[n];
        for (int i = 1; i <= n; i++) {
            x[i] = io.nextInt();
            s[i - 1] = x[i];
        }
        sortSafe(s);

        vals = new int[n + 2];
        int m = 0;
        for (int i = 0; i < n; i++)
            if (i == 0 || s[i] != s[i - 1]) vals[++m] = s[i];

        int pool = 20 * n + 10;
        lc = new int[pool];
        rc = new int[pool];
        sum = new long[pool];

        int[] roots = new int[n + 1];     // roots[0] = 0 = empty
        for (int i = 1; i <= n; i++)
            roots[i] = insert(roots[i - 1], 1, m,
                              lower(m, x[i]), x[i]);

        for (int t = 0; t < q; t++) {
            int a = io.nextInt(), b = io.nextInt();
            int rb = roots[b], ra = roots[a - 1];
            long reach = 0;
            while (true) {
                long got = atMost(rb, ra, m, reach + 1);
                if (got <= reach) break;
                reach = got;
            }
            io.println(reach + 1);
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
            int v = 0;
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

---

## 6. Complexity

Let `R ≈ 45` be the maximum number of greedy rounds.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Sort each range | `O(q·n log n)` | `O(n)` | ~7000 s → TLE |
| Merge-sort tree | `O(q·R·log²n)` | `O(n log n)` | ~30 s → TLE |
| Persistent + greedy | `O(n log n + q·R·log n)` | `O(n log n)` | ~0.8 s → AC |

`q · R · log n = 2·10⁵ × 45 × 18 ≈ 1.6·10⁸` array reads in the worst
case, and far fewer in practice because most ranges terminate in a
handful of rounds. The node pool is `20n` nodes × 16 bytes ≈ **64 MB**.

---

## 7. Gotchas

- **`long` for `reach` and every node sum.** The total is
  `n · max = 2·10⁵ × 10⁹ = 2·10¹⁴`. `reach + 1` as an `int` wraps
  negative and the loop never terminates. Toolkit trap 3.
- **The loop condition is `got <= reach`, not `got == reach`.** They
  are equal in theory, but writing `!=` turns any arithmetic slip
  into an infinite loop instead of a wrong answer.
- **Compress values, then binary-search with `lower`.** Using the raw
  value as a tree index would need a `10⁹`-wide axis: `30` levels,
  `6·10⁶` nodes, and a much worse cache profile.
- **Descend both roots in lock-step.** Computing `atMost(root_b)` and
  `atMost(root_{a−1})` as two separate descents doubles the constant
  on the hottest loop in the program.
- **`sum[0] = 0` and `lc[0] = rc[0] = 0`.** Node `0` must absorb every
  read on an empty version. Java zero-fills, so this is free — but
  only if `cnt` starts at `0` and you allocate with `++cnt`.
- **Shuffle before `Arrays.sort(int[])`.** Toolkit trap 4: dual-pivot
  quicksort has an adversarial worst case, and coin values are
  attacker-controlled input.

---

## 8. Interview angle

- **What is probed:** can you turn a sequential greedy into a batched
  one so that it only needs an aggregate query? That reframing — "I
  do not need the next coin, I need the sum of all small coins" — is
  the insight the whole problem hangs on.
- **The follow-up:** "bound the number of rounds." The Fibonacci
  argument (each round adds at least the previous round's total) is
  the expected answer; `O(log(total))` is what you must state.
- **Second follow-up:** "what other structures answer sum-of-values-
  below-a-threshold on an index range?" Merge-sort tree `O(log² n)`,
  wavelet tree `O(log V)`, persistent segment tree `O(log n)`, or
  Mo's algorithm offline at `O((n+q)√n)` — naming the menu and its
  costs is worth more than coding any one of them.
- **Transfers to:** LC 330 (Patching Array) for the greedy, and the
  whole k-th-smallest-in-range family for the structure.
