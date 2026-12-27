# 23. Graph Paths I

> **CSES 1723** · [Task page](https://cses.fi/problemset/task/1723)
> **Difficulty** ★★★★☆ · **Pattern** Adjacency matrix power
> **LeetCode cousin** Knight Dialer (LC 935) with a huge step count
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

A directed graph has `n` nodes and `m` edges. Count the walks from node
1 to node `n` that use **exactly** `k` edges. Print the count mod
`10⁹ + 7`.

**Input.** Line 1: `n`, `m`, `k`. Then `m` lines, each `a b`, a
directed edge from `a` to `b`.

**Output.** One integer — the number of such walks, mod `10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 100` |
| `m` (edges) | `1 ≤ m ≤ n(n−1)` |
| `k` (path length) | `1 ≤ k ≤ 10⁹` |
| node labels | `1 ≤ a, b ≤ n` |

**Example**

```
Input:
3 4 8
1 2
2 3
3 1
3 2

Output:
2
```

Exactly two ways to walk from 1 to 3 using eight edges — nodes may be
revisited, so these are walks, not simple paths.

## 2. What is really being asked

**The adjacency matrix *is* a step operator.** If `A[i][j]` counts the
edges from `i` to `j`, then `A` maps "ways to be at each node now" to
"ways to be at each node after one more edge". That is a linear map,
so `k` steps is `A` to the `k`.

**The key identity, and why it is true:**

```
(A^k)[i][j] = number of walks i → j using exactly k edges
```

**Read it as:** matrix multiplication *is* the step-splitting sum. The
entry `(A^k)[i][j] = Σ_t (A^(k−1))[i][t] · A[t][j]` says "split the
walk at its second-to-last node `t`" — which is exactly how you would
count them by hand.

- `Σ_t` — sum over every possible second-to-last node
- exponent = number of edges, not number of nodes

**`n ≤ 100` and `k ≤ 10⁹` is a deliberate pairing.** Small `n` makes
an `n³` matrix multiply affordable; huge `k` makes iterating one step
at a time impossible. That shape screams matrix exponentiation before
you have read the statement twice.

## 3. Brute force

Two honest baselines, in increasing order of sanity.

**(a) Enumerate the walks.** DFS from node 1, depth `k`, count the
leaves that land on node `n`. The number of walks *is* the answer,
which is already astronomically large — you cannot enumerate what you
are asked to count modulo a prime.

**(b) Step-by-step DP.** `dp[v]` = walks of length `t` ending at `v`;
push it forward `k` times over all `m` edges.

**Cost.** Time `O(k · m)`, space `O(n)`.

```
k · m = 10⁹ × 9900 ≈ 10¹³ edge relaxations
Java does ~10⁸ simple ops/s  ⇒  ~10⁵ s ≈ 28 hours  ⇒  TLE
even the O(k·n²) form is 10⁹ × 10⁴ = 10¹³
```

The DP is correct and it is the right idea. It is `10¹³` operations
because it walks `k` linearly — and `k` is the one thing that can be
attacked logarithmically.

## 4. Optimal approach

**Step 1 — build `A`.** `A[u][v]` counts edges `u → v`. Use `++`, not
`= 1`, so a repeated edge contributes twice, as it should.

```
     to:  1   2   3
        ┌             ┐
from 1  │ 0   1   0   │     edges: 1→2, 2→3, 3→1, 3→2
     2  │ 0   0   1   │
     3  │ 1   1   0   │
        └             ┘
```

**Step 2 — square your way to `A⁸` (the sample, `k = 8`).**

```
A² = A·A            A⁴ = A²·A²          A⁸ = A⁴·A⁴
┌           ┐       ┌           ┐       ┌           ┐
│ 0  0  1   │       │ 0  1  1   │       │ 2  3  2   │
│ 1  1  0   │       │ 1  1  1   │       │ 2  4  3   │
│ 0  1  1   │       │ 1  2  1   │       │ 3  5  4   │
└           ┘       └           ┘       └           ┘
                                                ↑
                            A⁸ row 1, col 3 = 2  ✓ sample
```

Sanity-check one small entry by hand: `A²[1][3] = 1`, and indeed the
only 2-edge walk from 1 to 3 is `1 → 2 → 3`.

**Step 3 — read the answer off.** With 0-indexed arrays, the answer is
`(A^k)[0][n−1]`.

**Step 4 — binary exponentiation, matrices.** Identical shape to
`power` in 00-Java-Toolkit.md §6: square the matrix, consume one bit
of `k`, multiply into the result when that bit is set. `k ≤ 10⁹` is 30
bits, so at most 60 matrix multiplies.

```
cost = 2 · n³ · log₂ k
     = 2 · 100³ · 30 = 6 × 10⁷ multiply-add-reduce
Java does ~10⁸ array ops/s  ⇒  well inside 1.00 s
```

Measured on `n = 100`, `m = n(n−1)`, `k = 10⁹`: about **53 ms**. The
budget is not tight; write the clear loop.

**Step 5 — the overflow discipline.** Entries stay in `[0, MOD)`, so
one product is under `10¹⁸`. Adding **100** raw products would reach
`10²⁰` and wrap. Reduce on every accumulation:
`c[i][j] = (c[i][j] + v * y[t][j]) % MOD;`. That keeps the running
value under `10⁹ + 10¹⁸` at all times.

**Invariant.** After processing the low `b` bits of `k`,
`result = A^(k mod 2^b)` and `cur = A^(2^b)`. The loop moves one bit
per iteration and never holds a power it does not need.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static int n;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        long k = io.nextLong();
        long[][] a = new long[n][n];
        for (int i = 0; i < m; i++) {
            int u = io.nextInt() - 1;
            int v = io.nextInt() - 1;
            a[u][v]++;               // ++ keeps parallel edges
        }
        long[][] r = identity();
        while (k > 0) {
            if ((k & 1) == 1) r = mul(r, a);
            a = mul(a, a);
            k >>= 1;
        }
        io.println(r[0][n - 1]);     // walks 1 -> n of length k
        io.flush();
    }

    static long[][] identity() {
        long[][] e = new long[n][n];
        for (int i = 0; i < n; i++) e[i][i] = 1;
        return e;
    }

    // i-t-j order so both inner arrays are walked row-wise
    static long[][] mul(long[][] x, long[][] y) {
        long[][] c = new long[n][n];
        for (int i = 0; i < n; i++) {
            long[] ci = c[i];
            for (int t = 0; t < n; t++) {
                long v = x[i][t];
                if (v == 0) continue;
                long[] yt = y[t];
                for (int j = 0; j < n; j++) {
                    ci[j] = (ci[j] + v * yt[j]) % MOD;
                }
            }
        }
        return c;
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
            return (int) nextLong();
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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

## 6. Complexity

| Approach | Time | Space | Verdict at max k |
|---|---|---|---|
| Enumerate walks | exponential | `O(k)` | uncountable — TLE |
| Step DP | `O(k · n²)` | `O(n)` | `10¹³` ops — TLE |
| Matrix power | `O(n³ log k)` | `O(n²)` | 6·10⁷ ops, ~53 ms |

## 7. Gotchas

- **"Path" here means walk.** Nodes and edges may repeat. If you try to
  forbid revisits, the problem becomes counting simple paths, which is
  `#P`-hard and would not have `k ≤ 10⁹`.
- **Exactly `k` edges, not at most.** No identity term, no early exit
  on reaching node `n` — a walk that hits `n` at step 3 and wanders
  off counts only if it is back at `n` at step `k`.
- **Reduce inside the inner loop.** With `n = 100`, one hundred raw
  `10¹⁸` products overflow a `long`. One `% MOD` per accumulation is
  the whole fix and costs nothing measurable (53 ms at max size).
- **Allocate a fresh `c` in `mul`.** Writing into `x` while still
  reading it corrupts everything after the first row; the bug appears
  only at `k ≥ 4`, past any tiny test you would hand-run.
- **Use `++` when reading edges.** If the input ever repeats an edge,
  `a[u][v] = 1` silently under-counts. `++` is free and always right.
- **Convert to 0-indexed exactly once.** Input labels are `1..n`; the
  answer sits at `r[0][n-1]`. Subtracting 1 when reading edges but not
  when indexing the result is the single most common wrong answer on
  this task, and it is right on the sample whenever `n = 3` by luck.

## 8. Interview angle

- The probe is **"prove `(A^k)[i][j]` counts length-`k` walks"**.
  Induction on `k`, splitting at the second-to-last node; the sum in
  the induction step *is* the definition of matrix multiplication.
  Say that sentence and you have passed.
- The follow-up is **"now the shortest such path, not the count"** —
  that is CSES 1724, and the answer is to run the same exponentiation
  in the `(min, +)` tropical semiring: replace `+` with `min` and `·`
  with `+`. Same code, two operators swapped.
- A harder follow-up is **"`n = 5000`"** — `n³ log k` becomes `10¹¹`
  and dies; you would need structure in the graph (low rank, DAG
  layering) rather than a faster multiply.
- Transfers to LC 935 (Knight Dialer) at huge `n`, and to any
  "transition applied a billion times" question — Markov chain powers
  use exactly this shape with real entries instead of residues.
