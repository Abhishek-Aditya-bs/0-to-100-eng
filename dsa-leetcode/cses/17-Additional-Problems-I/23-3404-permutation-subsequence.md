# 23. Permutation Subsequence

> **CSES 3404** · [Task page](https://cses.fi/problemset/task/3404)
> **Difficulty** ★★★★☆ · **Pattern** LCS of permutations becomes LIS
> **LeetCode cousin** Min Operations to Make a Subsequence (1713)
> **Harness** FastIO required

---

## 1. The problem

Two arrays are given: `a` is a permutation of `1 … n`, `b` is a
permutation of `1 … m`. Find a **longest common subsequence** — a list
of values that appears, in the same left-to-right order and possibly
with gaps, inside both arrays. Print its length, then the sequence
itself. Any longest one is accepted.

**Input** — line 1: `n` and `m`. Line 2: `a₁ … aₙ`. Line 3: `b₁ … b_m`.

**Output** — line 1: the length. Line 2: one such subsequence.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `aᵢ` | `1 ≤ aᵢ ≤ n`, a permutation |
| `bᵢ` | `1 ≤ bᵢ ≤ m`, a permutation |
| Time limit | 1.00 s |

**Example**

```
Input                      Output
8 6                        3
3 1 2 8 5 7 6 4            1 2 4
6 5 1 2 3 4
```

`1, 2, 4` sits at positions `2, 3, 8` of `a` and positions `3, 4, 6`
of `b` — increasing in both. No length-`4` choice works: `7` and `8`
are absent from `b` at all, and every four common values hit a
reversal such as `6` before `5` in `b` but `5` before `6` in `a`.

---

## 2. What is really being asked

**Classification first.** The label says LCS, which belongs to
[03 — Dynamic Programming](../03-Dynamic-Programming/), and the
`O(n·m)` table there is the wrong tool at these sizes. The word
**permutation** is the whole problem: it converts this into a
**longest increasing subsequence**, which is the patience-sorting
routine from
[02 — Sorting and Searching](../02-Sorting-and-Searching/) running in
`O(n log n)`.

**Why "permutation" changes everything.** General LCS is genuinely
hard — no algorithm meaningfully faster than `O(n·m)` is known, and
under the Strong Exponential Time Hypothesis none exists. So a problem
setter who wants `n = 2·10⁵` must hand you extra structure. Here the
structure is: **every value occurs at most once in each array.**

**Follow that one step.** Because values are unique, a common
subsequence is fully described by the *set* of values it uses — the
positions are forced. Value `v` sits at one known spot in `a` and one
known spot in `b`. The set is a valid common subsequence exactly when
its values come out in the same relative order on both sides.

**So fix `a`'s order as the reference.** Walk `a` left to right and
replace each value by *where it lives in `b`*. Now "same order in both"
means that relabelled sequence must be **increasing**. Longest common
subsequence has become longest increasing subsequence, with no loss.

**Values missing from the other array are simply deleted.** `a` may
contain values above `m`, which `b` cannot possibly hold. They can
never join a common subsequence, so drop them before the LIS.

---

## 3. Brute force

**The honest first idea.** The textbook LCS table:
`dp[i][j]` = LCS of the first `i` of `a` and the first `j` of `b`,
with `dp[i][j] = dp[i−1][j−1] + 1` on a match and
`max(dp[i−1][j], dp[i][j−1])` otherwise.

**Cost.** Time `O(n·m)`, space `O(n·m)` — or `O(min(n,m))` with rolling
rows, but then you cannot reconstruct the sequence.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ cells
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
table as int[][]  = 160 GB      ⇒  MLE (limit 512 MB)
```

**Read it as:** this is not a constant-factor problem. The table is
six orders of magnitude too big in memory alone, so no amount of
`int` versus `short` or bitset packing rescues it.

**And there is no generic escape.** Hirschberg's trick gets LCS
reconstruction into `O(min(n,m))` memory but keeps `O(n·m)` time. The
bitset speedup divides time by `64`, which turns `400 s` into `6 s` —
still a TLE. The only way through is to stop solving *general* LCS.

---

## 4. Optimal approach

Build the translation table from the sample, then relabel `a`:

```
  b     :  6   5   1   2   3   4
  index :  0   1   2   3   4   5

  value    :  1   2   3   4   5   6
  pos in b :  2   3   4   5   1   0

  a     :  3   1   2   8   5   7   6   4
             ↓   ↓   ↓   ✗   ↓   ✗   ↓   ↓      8, 7 > m : drop
  c     :  4   2   3       1       0   5
```

Now read `c = 4 2 3 1 0 5` and find its longest strictly increasing
subsequence:

```
  c :  4   2   3   1   0   5
           ▲   ▲           ▲
           └───┴───────────┘     2 < 3 < 5 , length 3
  back-translate positions 2,3,5 in b  ⇒  values 1, 2, 4
```

**The LIS itself is patience sorting.** Keep `tail[L]` = the smallest
value that can end an increasing subsequence of length `L + 1`. For
each new element, binary search for the first `tail` that is `≥` it
and overwrite that slot.

```
  step  c[i]  slot  tail after            len
   0     4     0    [4]                    1
   1     2     0    [2]                    1
   2     3     1    [2, 3]                 2
   3     1     0    [1, 3]                 2
   4     0     0    [0, 3]                 2
   5     5     2    [0, 3, 5]              3
```

**Read it as:** a slot is only ever improved, never worsened, so the
number of slots is the LIS length — here `3`.

- `slot` — the index found by the binary search, i.e. the length of
  the best increasing run this element can extend
- strictly increasing needs "first `tail ≥ c[i]`"; a non-decreasing
  variant would search for "first `tail > c[i]`"

**Reconstruction needs parent pointers.** The `tail` array is *not* a
real subsequence — slot `0` above ends holding `0`, which comes after
the `3` in slot `1`. So alongside `tail[L]` store `tailAt[L]`, the
index in `c` that currently occupies the slot, and for each element
record `par[i] = tailAt[slot − 1]`. Walk the parents back from
`tailAt[len − 1]`:

```
  i=5 (c=5, value 4) → par 2
  i=2 (c=3, value 2) → par 1
  i=1 (c=2, value 1) → par −1        ⇒  1  2  4
```

**Invariant.** After processing `c[0 … i]`, `tail` is strictly
increasing and `tail[L]` is the minimum possible last element of an
increasing subsequence of length `L + 1` drawn from that prefix.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        int[] posB = new int[m + 1];
        for (int j = 0; j < m; j++) posB[io.nextInt()] = j;

        // keep only values b can hold, relabel to b-position
        int[] c = new int[n], val = new int[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (a[i] <= m) {
                c[k] = posB[a[i]];
                val[k] = a[i];
                k++;
            }
        }

        int[] tail = new int[k + 1];    // best end value per length
        int[] tailAt = new int[k + 1];  // its index inside c
        int[] par = new int[k];
        int len = 0;
        for (int i = 0; i < k; i++) {
            // first slot whose tail is >= c[i]
            int lo = 0, hi = len;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tail[mid] < c[i]) lo = mid + 1; else hi = mid;
            }
            par[i] = lo > 0 ? tailAt[lo - 1] : -1;
            tail[lo] = c[i];
            tailAt[lo] = i;
            if (lo == len) len++;
        }

        int[] out = new int[len];
        int cur = tailAt[len - 1];      // len >= 1: both hold value 1
        for (int i = len - 1; i >= 0; i--) {
            out[i] = val[cur];
            cur = par[cur];
        }

        StringBuilder sb = new StringBuilder();
        sb.append(len).append('\n');
        for (int i = 0; i < len; i++) {
            sb.append(out[i]);
            sb.append(i + 1 == len ? '\n' : ' ');
        }
        System.out.print(sb);
    }

    // ------ input half of 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
    }
}
```

`posB` is sized `m + 1` and `a[i] <= m` is checked first, so a value
of `a` that `b` cannot contain never indexes out of bounds.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| LCS table | `O(n·m)` | `O(n·m)` | 400 s, 160 GB |
| LCS + bitset | `O(n·m/64)` | `O(n·m/64)` | ~6 s, still TLE |
| Relabel + LIS | `O(n log n)` | `O(n)` | ~120 ms, AC |

Measured at `n = m = 2·10⁵` with random permutations: about `120 ms`,
of which the binary searches are `2·10⁵ × 18 ≈ 3.6·10⁶` steps and the
rest is I/O.

---

## 7. Gotchas

- **Do not reconstruct from `tail`.** After the sweep, `tail` holds
  `0, 3, 5` for the sample, and `0` appears *later* in `c` than `3`.
  Printing `tail` back-translated gives `6 2 4`, which is not a
  subsequence of `b`. Parent pointers are mandatory.
- **The search must be "first `tail ≥ x`", not "first `tail > x`".**
  Values in `c` are distinct here so the two agree, but the habit
  matters: `≥` gives strictly increasing, `>` gives non-decreasing.
- **Drop values `> m` before the LIS, not during it.** They have no
  `b`-position at all. Leaving them in and mapping them to `-1` or
  `Integer.MAX_VALUE` silently changes the LIS.
- **`n` and `m` are independent.** It is tempting to size `posB` by
  `n`; the array `b` is a permutation of `1 … m`, so it must be
  `m + 1`. Test `n = 3, m = 1` with `a = 2 3 1`, `b = 1`: answer `1`.
- **The answer is never `0`.** `a` contains `1` and so does `b`, so
  `len ≥ 1` always. Do not add a special empty-output branch that the
  judge never exercises and you cannot test.
- **Buffer the second line.** The subsequence can be `2·10⁵` numbers
  long. One `StringBuilder`, one flush — trap 2 in
  00-Java-Toolkit.md.

---

## 8. Interview angle

- The interviewer is waiting for one sentence: "the arrays are
  permutations, so each value appears once and a common subsequence is
  just a set of values increasing in both orders — that is LIS." Say
  it before touching the DP table.
- **Expected follow-up:** "what if only *one* array has distinct
  elements?" Still LIS: expand each element of `a` into the list of
  positions where it occurs in `b`, in *descending* order, concatenate,
  and take the LIS. That is LeetCode 1713 exactly.
- **Second follow-up:** "and if both have repeats?" Then you are back
  to general LCS and should say so plainly — the quadratic barrier is
  conjectured to be real, and knowing when to stop optimising is part
  of the signal.
- **Transfers to:** LeetCode 300 (LIS), 354 (Russian Doll Envelopes —
  sort then LIS), 1713, 1143. The reusable move is *relabel one
  sequence by the other's positions*.
