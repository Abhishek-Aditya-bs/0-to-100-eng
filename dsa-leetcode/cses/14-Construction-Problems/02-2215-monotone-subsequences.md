# 02. Monotone Subsequences

> **CSES 2215** · [Task page](https://cses.fi/problemset/task/2215)
> **Difficulty** ★★★★☆ · **Pattern** Erdős–Szekeres block grid
> **LeetCode cousin** Longest Increasing Subsequence (LC 300), inverted
> — you are given the answer and must build the input
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

For each test, build a permutation of `1 … n` whose **longest monotone
subsequence has exactly `k` elements**. Monotone means increasing *or*
decreasing, so both directions are capped at `k` and at least one of
them must reach `k`. Print `IMPOSSIBLE` when no such permutation exists.

**Input.** Line 1: `t`. Then `t` lines, each with `n` and `k`.

**Output.** One line per test: the permutation, or `IMPOSSIBLE`.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 1000` |
| `n`, `k` | `1 ≤ k ≤ n ≤ 100` |
| Output volume | up to `10⁵` integers |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
3
5 3
5 2
7 7

Output:
2 1 4 5 3
IMPOSSIBLE
1 2 3 4 5 6 7
```

In `2 1 4 5 3` the longest run up is `2 4 5` and the longest run down
is `4 3` — three, as asked. For `n = 5, k = 2` no permutation works,
and §2 proves it. Any valid answer scores; the solution below prints
`3 2 1 5 4` for the first test and `7 6 5 4 3 2 1` for the third.

## 2. What is really being asked

**Start with the impossibility, because it dictates the construction.**
Suppose a permutation has no increasing run longer than `k` and no
decreasing run longer than `k`. Label every position `i` with a pair:

```
up[i]   = length of the longest increasing run ENDING at i
down[i] = length of the longest decreasing run ENDING at i
```

**Read it as:** each index carries its own two personal records.

**The labels are all distinct.** Take `i < j`. Either `p_i < p_j`, and
then the best increasing run ending at `i` extends to `j`, so
`up[j] > up[i]`; or `p_i > p_j`, and symmetrically `down[j] > down[i]`.
Either way the pairs differ. So `i ↦ (up[i], down[i])` is **injective**.

```
n distinct labels  ⊆  {1…k} × {1…k}   ⇒   n ≤ k²
```

**Read it as:** `n` pigeons, `k·k` holes, one pigeon per hole — that is
the Erdős–Szekeres theorem, and it is the entire impossibility proof.

- `⊆` — "is a subset of"; `×` — all ordered pairs from the two sets
- `↦` — "maps to"

**So the answer is `IMPOSSIBLE` exactly when `n > k²`.** Everything else
is the easy half: build a permutation that *fills* that `k × k` grid.
Verified exhaustively for `n ≤ 8` — the achievable `k` values are
precisely `{k : k² ≥ n}`.

## 3. Brute force

**The honest first idea.** Search permutations (backtracking with
pruning when a partial run already exceeds `k`), computing the longest
increasing and decreasing runs of each candidate.

**Cost.** Time `O(n! · n²)` per test, space `O(n)`.

```
n = 100  ⇒  100! ≈ 10¹⁵⁸ candidates
Java does ~10⁸ simple ops/s ⇒ heat death ⇒ TLE
even n = 11 with t = 1000 tests is already hopeless
```

**The tempting wrong fix.** "Sort blocks by size, use DP over the LIS
length." There is no DP here: you are not optimising anything, you are
*realising* a target. Constructive problems reward a closed-form shape,
and the pigeonhole proof in §2 hands you that shape — an injective map
into a `k × k` grid is a hint to *lay the values out as a grid*.

## 4. Optimal approach

**The construction: blocks of `k`, falling inside, rising across.**
Cut `1 … n` into consecutive blocks of `k` values (the last one may be
short). Inside a block, write the values in decreasing order. The
blocks themselves hold increasing value ranges.

```
n = 10, k = 4          blocks = ⌈10/4⌉ = 3

  values 9,10  ───────────────────────┐   blocks
  values 5..8  ─────────────┐         │   climb
  values 1..4  ─┐           │         │     ↑
                ▼           ▼         ▼
  p  =      [ 4 3 2 1 ] [ 8 7 6 5 ] [ 10 9 ]
              ↓ ↓ ↓ ↓     falling      falling
```

**Read it as:** three descending staircases, each starting higher than
the last one ended.

**Why the two lengths are forced.**

1. A decreasing subsequence cannot use two blocks — every value in a
   later block is larger. So it lives inside one block, and the longest
   is the biggest block: `min(n, k) = k`, since `k ≤ n` is given.
2. An increasing subsequence cannot use two values of the same block —
   inside a block values fall. So it takes at most one per block, and
   taking the last element of every block works: `⌈n/k⌉` exactly.
3. Therefore the longest monotone run is `max(k, ⌈n/k⌉)`.
4. That equals `k` iff `⌈n/k⌉ ≤ k` iff `n ≤ k²` — the same bound §2
   proved necessary. The construction is tight: it succeeds whenever
   anything succeeds.

**The grid view, which is the whole problem in one picture:**

```
        block 1   block 2   block 3      rows ≤ k  (falling runs)
          4         8         10         cols ≤ k  (rising runs)
          3         7          9
          2         6                    n ≤ rows · cols = k²
          1         5
```

**The invariant.** *Every prefix of the output is a sequence of
complete descending blocks with strictly increasing value ranges* — so
at every moment the longest falling run is the largest finished block
and the longest rising run is the number of blocks so far.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            int n = io.nextInt(), k = io.nextInt();
            if ((long) k * k < n) {   // Erdos-Szekeres bound broken
                io.println("IMPOSSIBLE");
                continue;
            }
            int start = 1;            // blocks of k, each reversed
            while (start <= n) {
                int end = Math.min(start + k - 1, n);
                for (int v = end; v >= start; v--) {
                    io.print(v);
                    io.print(v == start && end == n ? '\n' : ' ');
                }
                start = end + 1;
            }
        }
        io.flush();                   // MANDATORY
    }

    // ---------- harness (00-Java-Toolkit.md, trimmed) ----------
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

        void print(int v)      { sb.append(v); }
        void print(char c)     { sb.append(c); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**Verified** by a property checker, not a diff: all `5050` pairs with
`1 ≤ k ≤ n ≤ 100` in one run. For each, the checker recomputes the
longest increasing and decreasing runs in `O(n²)` and asserts the max
is exactly `k`, that the line is a permutation of `1…n`, and that
`IMPOSSIBLE` appears on exactly the `615` pairs with `n > k²`.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Search permutations | `O(n!·n²)` | `O(n)` | hopeless past `n = 10` |
| Blocks of `k` | `O(n)` per test | `O(1)` | `10⁵` values, instant |

The whole run is `O(Σn) ≤ 10⁵` character appends — the output volume,
not the algorithm, is the only cost.

## 7. Gotchas

- **The test is `n > k²`, not `k > n` or `n > 2k`.** Writing
  `k * k < n` with `int` is safe here (`k ≤ 100`), but make
  `(long) k * k` the habit — at `k = 10⁵` the square overflows `int`
  and you would silently print `IMPOSSIBLE` for feasible tests.
- **Direction matters.** Falling inside, rising across. Rising in
  *both* gives the identity permutation, whose longest run is `n`.
  Falling in *both* gives the full reverse — also `n`.
- **`k ≤ n` is guaranteed**, which is what makes the first block full
  and pins the falling run at exactly `k`. Without that guarantee you
  would also need `k ≤ n` as an explicit feasibility check.
- **Spelling and case.** `IMPOSSIBLE`, all caps, alone on its line.
- **`t = 1000` tests.** Accumulate everything in one `StringBuilder`
  and flush once — trap 2 in `00-Java-Toolkit.md`.
- **`k = 1`** is feasible only at `n = 1` (`1 > 1²` is false), and the
  code handles it as a single block of size 1.

## 8. Interview angle

- **The probe is whether you reach for a bound before a construction.**
  Strong candidates say "there is an obstruction, let me find it"
  within a minute. The `(up[i], down[i])` injection is a reusable
  device: pair up two monotone statistics and count the pairs.
- **The follow-up is Dilworth.** Erdős–Szekeres is the special case of
  Dilworth's theorem for the partial order "later *and* larger": the
  longest decreasing run is the minimum number of increasing chains
  that cover the sequence — which is exactly what patience sorting
  computes, one pile per chain.
- **The coding follow-up is LC 300**, LIS in `O(n log n)`. Say out loud
  that patience sorting's pile count *is* the LIS length, and that the
  blocks you just built are those piles, pre-cooked.
- **Transfers to:** any "does a configuration with target `x` exist"
  question — find the extremal bound, prove it, then meet it exactly.
