# 01. Meet in the Middle

> **CSES 1628** · [Task page](https://cses.fi/problemset/task/1628)
> **Difficulty** ★★★★☆ · **Pattern** Split the exponent in half
> **LeetCode cousin** Closest Subsequence Sum (LC 1755) — same
> `n ≤ 40` split-and-match skeleton, different final merge
> **Harness** BufferedReader is fine — the input is 41 numbers

---

## 1. The problem

You are given `n` numbers and a target `x`. Count how many **subsets**
of those numbers add up to exactly `x`. Subsets are identified by which
positions they use, so two equal values at different positions make two
different subsets.

**Input.** First line: `n` and `x`. Second line: `n` integers
`t₁ … tₙ`.

**Output.** One integer — the number of subsets with sum `x`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 40` |
| `x` | `1 ≤ x ≤ 10⁹` |
| `tᵢ` | `1 ≤ tᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4 5
1 2 3 2

Output
3
```

The array is `[1, 2, 3, 2]`. Positions `{1,2,4}` give `1+2+2 = 5`,
positions `{2,3}` give `2+3 = 5`, positions `{3,4}` give `3+2 = 5`.
The last two are different subsets even though both read "2 and 3" —
counting is by position, not by value.

---

## 2. What is really being asked

**`n ≤ 40` is the whole statement.** That bound is a signature. It is
too big for `2ⁿ` and too small for anything polynomial to be needed,
and the sums reach `4·10¹⁰` so no knapsack table over the value axis
fits. Whenever you see `n` between 30 and 44 with no other structure,
the intended answer is **meet in the middle**.

**The trick is turning one exponent into two.** A subset of the whole
array is a subset of the left half glued to a subset of the right half,
and the sums simply add. So instead of walking `2⁴⁰` whole subsets you
walk `2²⁰` left subsets and `2²⁰` right subsets and ask how often one
from each column pairs up to `x`.

**That "how often does it pair up" step is a sorted-array lookup**, the
same two-sum-with-duplicates move you already know from hash maps. Sort
one column, and each element of the other column costs one binary
search instead of a scan.

---

## 3. Brute force

Enumerate every subset of all `n` items, add it up, compare to `x`.
One loop over masks `0 … 2ⁿ − 1`, one inner loop over bits.

**Cost.** Time `O(2ⁿ · n)`, space `O(1)`.

```
n = 40  ⇒  2⁴⁰ = 1.1 × 10¹² masks
each mask costs ≈ 40 bit tests ⇒ 4.4 × 10¹³ ops
Java does ~10⁸ simple ops/s ⇒ ~5 days ⇒ TLE (limit 1.00 s)
```

Even the `O(1)`-per-mask version that reuses `sum[mask & (mask-1)]`
needs `1.1 × 10¹²` steps — about 3 hours. **And the knapsack escape
does not exist here:** the usual fix is a DP over the sum axis,
`O(n · x)`, which at `x = 10⁹` is `4·10¹⁰` cells. Both axes are huge.

---

## 4. Optimal approach

Split the array down the middle. Enumerate each half completely — that
is only `2²⁰ ≈ 10⁶` sums per side, which is cheap — then merge.

```
n = 40 items
┌───────────────────┬───────────────────┐
│   left half A     │   right half B    │
│   items 0 .. 19   │   items 20 .. 39  │
└───────────────────┴───────────────────┘
          │                    │
     2²⁰ subset sums      2²⁰ subset sums
     (1 048 576)          (1 048 576)
          │                    │
          │               sort ascending
          ▼                    ▼
   for each sA:   how many sB equal  x − sA ?
                  upper(B, k) − lower(B, k)
```

**Read it as:** every subset of the full array splits uniquely into one
subset of A and one subset of B, so the count of subsets summing to `x`
is the sum over left sums `sA` of the number of right sums equal to
`x − sA`.

1. `ka = n/2`, `kb = n − ka`. For `n = 40` that is 20 and 20; for odd
   `n` the right half gets the extra item.
2. Build `A[0 … 2^ka − 1]` where `A[mask]` is the sum of the left items
   selected by `mask`. Build it in `O(2^ka)`, not `O(2^ka · ka)`, with
   the layered recurrence below.
3. Do the same for `B`, then sort `B`.
4. For each `sA`, let `k = x − sA`. If `k < 0`, skip — every `tᵢ ≥ 1`
   so no subset sum is negative. Otherwise add
   `upper(B, k) − lower(B, k)`.

**Building the sums in `O(2^k)`.** Process items one at a time. After
item `i` is folded in, masks `0 … 2^(i+1) − 1` are correct:

```
s[m | (1<<i)] = s[m] + t[i]      for every m < (1<<i)
```

**Read it as:** the subsets that use item `i` are exactly the subsets
that do not use it, each with `t[i]` added. Total work is
`1 + 2 + 4 + … + 2^(k−1) = 2^k − 1` additions.

**Invariant.** After the loop over the left half finishes, `ans` counts
exactly the pairs `(maskA, maskB)` with `A[maskA] + B[maskB] = x`, and
that map from pairs to whole subsets is a bijection.

**Why the shuffle before the sort.** `Arrays.sort(long[])` is
dual-pivot quicksort with an adversarial `O(n²)` case (trap 4 in
`00-Java-Toolkit.md`). Subset-sum arrays are extremely structured —
long runs, many duplicates — so shuffling first is cheap insurance on a
`10⁶`-element array.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();
        int[] t = new int[n];
        for (int i = 0; i < n; i++) t[i] = io.nextInt();

        int ka = n / 2;                 // left half size
        long[] a = subsetSums(t, 0, ka);
        long[] b = subsetSums(t, ka, n - ka);

        shuffle(b);                     // kill quicksort worst case
        Arrays.sort(b);

        long ans = 0;
        for (long sa : a) {
            long need = x - sa;
            if (need < 0) continue;     // every t[i] >= 1
            ans += upper(b, need) - lower(b, need);
        }
        io.println(ans);
        io.flush();
    }

    // s[mask] = sum of t[off .. off+k-1] chosen by mask, in O(2^k)
    static long[] subsetSums(int[] t, int off, int k) {
        long[] s = new long[1 << k];
        for (int i = 0; i < k; i++) {
            int bit = 1 << i;
            long v = t[off + i];
            for (int m = 0; m < bit; m++) s[m | bit] = s[m] + v;
        }
        return s;
    }

    // first index with a[idx] >= key
    static int lower(long[] a, long key) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    // first index with a[idx] > key
    static int upper(long[] a, long key) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] <= key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    static void shuffle(long[] a) {
        Random r = new Random(987654321L);
        for (int i = a.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            long tmp = a[i]; a[i] = a[j]; a[j] = tmp;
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
            return (int) nextLong();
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

---

## 6. Complexity

Let `h = n/2`, so `2ʰ ≈ 10⁶` when `n = 40`.

| Approach | Time | Space | Verdict at n = 40 |
|---|---|---|---|
| Enumerate all subsets | `O(2ⁿ)` | `O(1)` | ~3 h — TLE |
| Sum-axis knapsack | `O(n·x)` | `O(x)` | `4·10¹⁰` — TLE + MLE |
| Meet in the middle | `O(2ʰ · h)` | `O(2ʰ)` | ~0.25 s — AC |

The `h` factor is the sort and the binary searches:
`2 · 10⁶ · 20 ≈ 4·10⁷` comparisons. Memory is two `long[1<<20]`
arrays, `2 × 8 MB = 16 MB`, comfortably under 512 MB.

---

## 7. Gotchas

- **Sums overflow `int`.** `40 × 10⁹ = 4·10¹⁰`. The sum arrays, `x`,
  and the answer are all `long`. The answer itself can reach `2⁴⁰`
  when every `tᵢ` is chosen to make many subsets tie.
- **Count, do not deduplicate.** Equal values at different positions
  are different subsets, which is why the sample answer is 3 and not 2.
  Never collapse duplicate sums into a set.
- **The empty subset takes care of itself.** Its sum is 0 and `x ≥ 1`,
  so it never matches. If the constraints ever allowed `x = 0` you
  would have to decide whether to count it.
- **`n = 1` must still work.** Then `ka = 0`, and `subsetSums` returns
  the one-element array `{0}` — the loop over `k` never runs. Check
  that your split code does not assume both halves are non-empty.
- **Do not use `HashMap<Long,Long>` for the merge.** It works on paper
  and boxes `10⁶` keys in practice — trap 6 of the toolkit. A sorted
  `long[]` with two hand-written binary searches is the same
  asymptotics at a tenth of the constant.

---

## 8. Interview angle

- **The tell is the constraint, and interviewers test that you see
  it.** Say out loud: "`n ≤ 40` with a huge value range means meet in
  the middle, `O(2^(n/2))`." That sentence is most of the signal.
- **The natural follow-up is "now find the subset sum closest to `x`"**
  (exactly LC 1755). Same split, but the merge becomes a two-pointer
  sweep over sorted `A` ascending and sorted `B` descending, or a
  `lower(B, x − sA)` plus its predecessor.
- **Transfers to:** LC 1755 Closest Subsequence Sum, LC 805 Split Array
  With Same Average, LC 956 Tallest Billboard. All three are "`n` is
  around 20-40, so split or DP over reachable states, never `2ⁿ`".
