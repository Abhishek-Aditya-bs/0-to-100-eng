# 01. Inverse Inversions

> **CSES 2214** · [Task page](https://cses.fi/problemset/task/2214)
> **Difficulty** ★★★☆☆ · **Pattern** Greedy inversion budget
> **LeetCode cousin** Count of Smaller Numbers After Self (LC 315),
> run in reverse — there you count them, here you are handed the count
> **Harness** FastIO required — one output line of 10⁶ integers

## 1. The problem

Build a permutation of `1, 2, …, n` with **exactly** `k` inversions,
where an inversion is a pair of positions `a < b` with `p_a > p_b`.
Any valid permutation is accepted.

**Input.** One line: `n` and `k`.

**Output.** One line: the `n` values of the permutation.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| `k` | `0 ≤ k ≤ n(n−1)/2` |
| max `k` at `n = 10⁶` | `499 999 500 000 ≈ 5·10¹¹` → **`long`** |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5 4

Output:
1 5 2 4 3
```

The inverted pairs are `(5,2) (5,4) (5,3) (4,3)` — four of them. This
task has a **special judge**: the solution below prints `5 1 2 3 4`,
which also has exactly four, and scores.

## 2. What is really being asked

**Inversions are a budget, not a structure.** Forget the pairs and ask
instead: *writing the permutation left to right, what does each new
value cost me?* That turns the task into making change for `k`.

**The object behind the costume is the Lehmer code.** For a permutation
`p`, let `c_i` be the number of positions `j > i` with `p_j < p_i` —
how many still-unplaced values are smaller than the one I just placed.

```
digit range   0 ≤ c_i ≤ n − i        (i = 1 … n)
total         Σ c_i = k              (i = 1 … n)
```

**Read it as:** the first slot can cost anything from 0 to `n−1`, the
next from 0 to `n−2`, and the total spend is the inversion count.

- `c_i` — the i-th Lehmer digit: rank of `p_i` among the values that
  are still unused, counted from 0
- `Σ` — sum over all positions

**The map is a bijection.** Every digit vector obeying those ranges
comes from exactly one permutation (place the `(c_i + 1)`-th smallest
unused value at position `i`), and every permutation gives exactly one
vector. Achievable inversion counts = achievable sums:

```
min Σ = 0                        (all digits 0 → identity)
max Σ = (n−1) + (n−2) + … + 0 = n(n−1)/2
```

and every integer between them is hit, because the digits are
independent and each one moves in steps of 1. **That is the whole
existence theorem: a solution exists iff `0 ≤ k ≤ n(n−1)/2`, which the
constraints already guarantee — this problem is never `IMPOSSIBLE`.**

## 3. Brute force

**The honest first idea.** Enumerate permutations in lexicographic
order, count inversions of each, stop at the first with `k`.

**Cost.** Time `O(n! · n log n)`, space `O(n)`.

```
n = 12  ⇒  12! ≈ 4.8 × 10⁸ permutations, each costing n log n
Java does ~10⁸ simple ops/s  ⇒  minutes  ⇒  TLE at n = 12
the real limit is n = 10⁶
```

**The respectable-but-heavier route.** Choose the digits greedily —
`c_i = min(k, n−i)` — then materialise the permutation by extracting
the `(c_i + 1)`-th smallest unused value with an order-statistic
Fenwick tree: `10⁶ × 20 = 2·10⁷` cache-missing tree descents. It
passes, and it answers a *different* problem (arbitrary digit vector).
Our greedy yields digits of one special shape, and that shape collapses
the data structure into a `for` loop.

## 4. Optimal approach

**The shape.** Spend greedily from the left: always take the largest
value you can still afford. The moment you cannot afford the maximum,
one value settles the whole remaining debt, and the rest is free.

```
┌──────────────────┬───────┬───────────────────────┐
│ descending block │ pivot │ ascending tail        │
│ n, n−1, n−2, …   │ lo+k  │ the rest, increasing  │
│ each costs m−1   │ costs │ costs 0 each          │
│ (the maximum)    │   k   │                       │
└──────────────────┴───────┴───────────────────────┘
```

**Worked trace,** `n = 7`, `k = 11` (maximum would be `7·6/2 = 21`):

```
step  unplaced   m   m−1   k    take          k after
  1   {1..7}     7    6    11   7  (the max)     5
  2   {1..6}     6    5     5   6  (the max)     0
  3   {1..5}     5    4     0   1  (lo + k)      0
  4   tail       -    -     0   2 3 4 5          0

result   7 6 1 2 3 4 5
check    7 beats 6 values, 6 beats 5 values, 6+5 = 11 ✓
```

**Read it as:** two full-price picks eat 6 and 5 of the budget, the
third pick costs the leftover 0, and the tail is free.

**The steps.**

1. Keep the unused values as a contiguous range `[lo, hi]`, size
   `m = hi − lo + 1`.
2. If `k ≥ m − 1`, emit `hi` (it jumps over all `m−1` smaller values),
   set `k −= m − 1`, `hi −= 1`. The range stays contiguous.
3. Otherwise `k < m − 1`: emit `lo + k`. It jumps over exactly the `k`
   values `lo … lo+k−1`, paying the debt off in one move.
4. Emit everything still unused in increasing order — zero inversions
   among them, and none against the pivot beyond the `k` counted.
5. Steps 1–2 run ≤ `n` times, step 4 is one sweep: `O(n)` total.

**The invariant.** *Before every pick, the unused values form the
contiguous range `[lo, hi]` and the unpaid debt satisfies
`0 ≤ k ≤ m(m−1)/2`.* Step 2 preserves it:

```
k − (m−1) ≤ m(m−1)/2 − (m−1) = (m−1)(m−2)/2
```

**Read it as:** after spending the maximum on one slot, the remaining
debt still fits inside the maximum the shorter suffix can pay. The
greedy therefore never paints itself into a corner.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long k = io.nextLong();      // up to 5·10^11, never int

        int[] p = new int[n];
        int at = 0, lo = 1, hi = n;
        while (lo <= hi) {
            int m = hi - lo + 1;     // values still unplaced
            if (k >= m - 1) {        // biggest left: m-1 new pairs
                k -= m - 1;
                p[at++] = hi--;
            } else {
                int mid = lo + (int) k;   // safe: k < m - 1 <= n
                p[at++] = mid;            // pays the debt exactly
                for (int v = lo; v <= hi; v++)
                    if (v != mid) p[at++] = v;
                break;               // tail is free, k is 0 now
            }
        }

        for (int i = 0; i < n; i++) {
            io.print(p[i]);
            io.print(i + 1 == n ? '\n' : ' ');
        }
        io.flush();                  // MANDATORY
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(int v)  { sb.append(v); }
        void print(char c) { sb.append(c); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**Verified** by a property checker, not a diff: every `(n, k)` with
`n ≤ 8`, plus random and extremal `k` for `n` up to 1000, plus
`n = 10⁶` at `k = 0`, `k = max/2`, `k = max`. The checker re-counts
inversions with a Fenwick tree and asserts the output is a permutation
of `1…n`. Largest case ran in **0.12 s**.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate permutations | `O(n!·n log n)` | `O(n)` | dies past `n = 11` |
| Lehmer digits + Fenwick | `O(n log n)` | `O(n)` | passes, 20× the work |
| Greedy contiguous range | `O(n)` | `O(n)` | 0.12 s at `n = 10⁶` |

## 7. Gotchas

- **`k` is a `long`.** `n(n−1)/2 = 5·10¹¹` at `n = 10⁶`. Reading it
  with `nextInt` silently wraps and you construct a permutation for a
  garbage target. This is trap 3 from `00-Java-Toolkit.md`.
- **The cast `(int) k` is only safe inside the `else`.** There
  `k < m − 1 ≤ n − 1 < 2³¹`. Do not hoist it above the branch.
- **Test `k >= m - 1`, not `k > m - 1`.** When they are equal you still
  want the maximum, and at `m = 1` the test `0 >= 0` ends the loop.
  `n = 1` is legal and rides on exactly that branch.
- **One flush, not 10⁶ prints.** `println` inside the output loop turns
  a 0.12 s run into a timeout — trap 2 in the toolkit.
- **Never `IMPOSSIBLE`.** The constraints hand you `k ≤ n(n−1)/2`, and
  §2 shows every value in `[0, n(n−1)/2]` is reachable. If you print a
  guard for impossibility you have misread the bound.

## 8. Interview angle

- **The probe is the bijection.** "Can you always do it?" is the real
  question; "here is a permutation" is the easy half. Answer with the
  Lehmer code — independent digits with ranges `n−1, n−2, …, 0` — and
  the bound falls out of a sum, not a search.
- **The follow-up is the inverse direction:** *count* the inversions of
  a given array in `O(n log n)` — LC 315 / merge-sort counting, the
  same digit vector read the other way. Then: "now give me the
  lexicographically smallest permutation with `k` inversions." Same
  greedy, mirrored — spend late, so the *suffix* carries the descent.
- **Transfers to:** LC 60 Permutation Sequence (the identical digit
  decomposition, with factorial weights instead of unit weights).
