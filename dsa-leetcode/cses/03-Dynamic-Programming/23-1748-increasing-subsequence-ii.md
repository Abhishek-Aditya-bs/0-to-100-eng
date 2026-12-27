# 23. Increasing Subsequence II

> **CSES 1748** · [Task page](https://cses.fi/problemset/task/1748)
> **Difficulty** ★★★★☆ · **Pattern** Counting DP over a Fenwick tree
> **LeetCode cousin** Count of Smaller Numbers After Self — LC 315
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

Given an array of `n` integers, count its **strictly increasing
subsequences**, modulo `10⁹ + 7`. Subsequences are identified by
positions, so two of them are different whenever the index sets
differ, even if the values happen to match. The empty subsequence
does not count.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** One integer — the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Modulus | `10⁹ + 7` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input:
3
2 1 3

Output:
5
```

The five are the singletons `[2]`, `[1]`, `[3]`, plus `[2,3]` and
`[1,3]`. The pair `[2,1]` is decreasing, so it is out.

## 2. What is really being asked

**This is problem 18 with the objective swapped.** Increasing
Subsequence asked for the *longest*; this asks *how many*. Same
underlying object, different semiring: `max` becomes `+`, and the
patience-sorting trick does not survive the swap.

**Count by where the subsequence ends.** Let `dp[i]` be the number of
increasing subsequences whose last element is position `i`. Then
`dp[i] = 1 + Σ dp[j]` over earlier positions holding a smaller value —
the `1` is `x[i]` standing alone, and each earlier `j` contributes all
of its subsequences, each extended by `x[i]`. No double counting,
because every subsequence has exactly one last element.

**The inner sum is a prefix sum over values, not positions.** Written
naively it is an `O(n)` scan. But "sum of `dp` over everything already
inserted whose value is below `x[i]`" is exactly what a **Fenwick
tree** answers in `O(log n)` — provided the tree is indexed by value.

**Values reach `10⁹`, so compress first.** Replace each value by its
rank in the sorted array. Order is all the algorithm cares about, so
ranks lose nothing and shrink the tree to `n` slots.

## 3. Brute force

**The honest first idea.** Enumerate all `2ⁿ` subsequences and test
each for increase. `O(2ⁿ · n)` — a non-starter past `n = 25`, and the
answer for `n = 2·10⁵` is astronomically large, which is the hint that
the modulus exists.

**The real brute force** is the `O(n²)` DP, and it is the version you
write on the whiteboard first:

| Piece | Definition |
|---|---|
| State | `dp[i]` = increasing subsequences **ending at** index `i` |
| Transition | `dp[i] = 1 + Σ dp[j]` for `j < i` with `x[j] < x[i]` |
| Base case | the `+1`: the one-element subsequence `[x[i]]` |
| Answer | `Σ dp[i] mod 10⁹+7` — a sum, not a max |
| Order | `i` left to right |

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ inner steps
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

Note the structural difference from problem 18: there the inner `max`
could be replaced by a greedy `tails` array. A sum has no such greedy
shortcut, so you must pay for a real data structure.

## 4. Optimal approach

**The Fenwick tree indexed by value rank.** Sweep left to right. Before
touching position `i`, every earlier position has deposited its `dp`
value at its own rank. The transition is one prefix query.

```
  value rank →      1     2     3     4     5     6
  dp mass in tree: [3]   [1]   [0]   [ ]   [2]   [ ]
                    \_____ _____/
                          ▼
   x[i] has rank 4  ⇒  query ranks 1 … 3  ⇒  sum = 4
                       dp[i] = 1 + 4 = 5
                       then deposit 5 at rank 4
```

The query stops at `rank − 1`, never `rank`: equal values may not sit
next to each other in a strictly increasing subsequence.

**The DP, stated flat:**

| Piece | Definition |
|---|---|
| State | `dp[i]` = increasing subsequences ending at index `i` |
| Transition | `dp[i] = 1 + tree.query(rank(x[i]) − 1)` |
| Base case | tree empty ⇒ first element gets `dp = 1` |
| Answer | running sum of every `dp[i]`, mod `10⁹ + 7` |
| Order | `i` left to right; deposit `dp[i]` before moving on |

**Read it as:** the tree always holds "total subsequence count so far,
bucketed by the value each one ends on", so a prefix query is "all the
subsequences I am allowed to extend".

- `rank(v)` — 1-based position of `v` in the sorted array (ties share
  a rank, which is exactly what strictness needs)
- `query(k)` — sum of deposits at ranks `1 … k`; `query(0) = 0`
- the deposit is `dp[i]`, already reduced mod `10⁹ + 7`

**Invariant.** After step `i`, the Fenwick tree stores, for every rank
`r`, the total number of increasing subsequences among `x[0 … i]` whose
last element has rank `r`.

The steps:

1. Copy the values, shuffle, sort — the shuffle is the toolkit's
   trap-4 guard against quicksort's adversarial worst case.
2. `rank(v)` is a lower-bound binary search into that sorted copy,
   plus one for 1-based Fenwick indexing.
3. Sweep `i = 0 … n−1`: query `rank − 1`, add one, deposit, accumulate.
4. Print the accumulator.

**The sample, filled in** (`x = 2 1 3`, ranks `2 1 3`):

```
i    x[i]  rank  query(rank-1)  dp[i]  running answer
0     2      2        0            1          1
1     1      1        0            1          2
2     3      3     dp[0]+dp[1]=2   3          5
```

And the tree contents, by rank, after each step:

```
after i    rank 1 (value 1)  rank 2 (value 2)  rank 3 (value 3)
   0              0                 1                 0
   1              1                 1                 0
   2              1                 1                 3
```

Row `i = 2` is the whole algorithm: value 3 outranks both earlier
values, so it extends all 2 of their subsequences and adds itself,
giving `dp = 3`. The answer `1 + 1 + 3 = 5` matches the five listed
in section 1.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] bit;
    static int K;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] x = new int[n];
        for (int i = 0; i < n; i++) x[i] = io.nextInt();

        int[] sorted = x.clone();
        shuffle(sorted);                  // toolkit trap 4 guard
        Arrays.sort(sorted);

        K = n;
        bit = new long[K + 1];
        long ans = 0;
        for (int i = 0; i < n; i++) {
            int r = lowerBound(sorted, x[i]) + 1;   // 1-based rank
            long dp = (query(r - 1) + 1) % MOD;     // +1: x[i] alone
            add(r, dp);
            ans = (ans + dp) % MOD;
        }
        io.println(ans);
        io.flush();
    }

    // first index with a[idx] >= v
    static int lowerBound(int[] a, int v) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < v) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    static void add(int i, long v) {
        for (; i <= K; i += i & -i) bit[i] = (bit[i] + v) % MOD;
    }

    // sum of ranks 1..i, or 0 when i == 0
    static long query(int i) {
        long s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s % MOD;
    }

    static void shuffle(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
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
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All subsequences | `O(2ⁿ · n)` | `O(n)` | hopeless past n=25 |
| Pairwise counting DP | `O(n²)` | `O(n)` | ~200 s, TLE |
| Fenwick counting DP | `O(n log n)` | `O(n)` | ~0.15 s, AC |

Measured at `n = 2·10⁵` with random values: 0.15 s wall time including
JVM startup. The sort dominates; the `4·10⁵` Fenwick walks of depth 18
are almost free.

## 7. Gotchas

- **Query `rank − 1`, not `rank`.** Including your own rank counts
  subsequences that end on an equal value, which breaks strictness.
  Test `5 5 5 5` — it must print `4`, one per singleton.
- **Reduce inside the tree, not just at the end.** Each node holds a
  value below `10⁹`; a query walks at most 18 nodes, so the raw sum
  reaches `1.8·10¹⁰` — fine for `long`, fatal for `int` (trap 3). Keep
  `bit` as `long[]` and take `%` once per query and once per add.
- **The empty subsequence is excluded.** The `+1` in the transition is
  the singleton, not the empty set; there is no extra `1` at the end.
- **Compress the values.** A tree over `10⁹` slots does not exist in
  512 MB. Ranks over the sorted copy give `n` slots and preserve every
  comparison the algorithm makes.
- **Shuffle before `Arrays.sort(int[])`.** Dual-pivot quicksort has an
  adversarial `O(n²)` case and the input here is raw user data —
  toolkit §4.2. Four lines of Fisher-Yates remove the risk entirely.
- **`query(0)` must return `0`,** which the `i > 0` loop guard gives
  for free. A Fenwick tree written 0-indexed hangs here instead.

## 8. Interview angle

- The probe is whether you notice that **`max` and `+` need different
  machinery**. Candidates who solved LIS with `tails` often try to
  reuse it and stall. Say explicitly: "counting kills the greedy, so I
  need a prefix-sum structure over values."
- The standard follow-up is **"count only the longest ones"** — carry a
  pair `(length, count)` in each Fenwick node and combine with "longer
  wins, equal lengths add". That is LC 673 and it is the same tree.
- Another follow-up: **non-decreasing instead of strictly increasing**
  — query `rank` rather than `rank − 1`, but now you must deposit
  after querying so an element never extends its own equals. Walk
  through that ordering out loud; it is where people slip.
- Transfers to LC 315 Count of Smaller Numbers After Self, LC 673
  Number of Longest Increasing Subsequence, and LC 493 Reverse Pairs —
  all "Fenwick tree over compressed values while sweeping".
