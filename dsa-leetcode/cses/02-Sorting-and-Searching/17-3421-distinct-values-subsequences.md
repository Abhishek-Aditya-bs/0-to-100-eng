# 17. Distinct Values Subsequences

> **CSES 3421** · [Task page](https://cses.fi/problemset/task/3421)
> **Difficulty** ★★☆☆☆ · **Pattern** Multiplication principle on multiplicities
> **LeetCode cousin** Distinct Subsequences II — LC 940 (counts strings, not index sets)
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, count the non-empty **subsequences**
in which every element is distinct. A subsequence picks elements left
to right and may skip any of them; two picks are different when their
*index sets* differ, even if the values coincide. Report the count
modulo `10⁹ + 7`.

**Input.** First line: `n`. Second line: `x₁ … xₙ`.

**Output.** The number of distinct-valued subsequences, mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
1 2 1 3

Output:
11
```

Four singletons (`[1]` twice — indices 0 and 2 — plus `[2]`, `[3]`),
five pairs (`[1,2]`, `[2,1]`, `[1,3]` twice, `[2,3]`), and two
triples (`[1,2,3]`, `[2,1,3]`). Total `4 + 5 + 2 = 11`.

## 2. What is really being asked

**Order is irrelevant, and that is the whole trick.** A subsequence is
picked by choosing an index set; the left-to-right order is then
forced. So "how many valid subsequences" is really "how many valid
index sets", and index sets do not care about position at all.

**A valid index set picks at most one index per value.** That is
exactly the distinctness condition, restated. So build one
independently for each distinct value `v`: either take none of its
`cᵥ` occurrences, or take exactly one of them — `cᵥ + 1` options.
Choices for different values never interact.

**That is the multiplication principle, and the array melts.** No
scanning, no window, no DP. Count how many times each value occurs,
multiply `(cᵥ + 1)` over all distinct values, subtract the one empty
choice. Note the contrast with problem 16: *subarrays* are contiguous
and need a sliding window; *subsequences* are free and need counting.

## 3. Brute force

**The honest first idea.** Enumerate every subset of indices with a
bitmask, check each one for duplicate values, count the survivors.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  2ⁿ subsets. 2⁶⁴ alone is 1.8·10¹⁹.
The budget table caps O(2ⁿ) at n ≈ 20  ⇒  hopeless by ~10⁵⁹⁴⁰⁰
```

This is not "too slow by a factor", it is off by more orders of
magnitude than there are atoms in the universe. Say it, then move on.

**The DP reflex also fails — say why.** The instinct is
`dp[i] = ` ways using the first `i` elements. But whether element
`i+1` may join depends on *which values* were already taken, not on
how many ways there were. Carrying that set means `2ᵈ` states for `d`
distinct values. Distinctness is not a prefix-summarisable property,
so the sequential DP is the wrong shape entirely — and recognising
that is what pushes you to count by value instead of by position.

## 4. Optimal approach

Group the array by value and make one independent decision per group.

```
a = 1 2 1 3        distinct values and their occurrences

  value 1  →  indices {0, 2}    options: {} {0} {2}     = 3
  value 2  →  index   {1}       options: {} {1}         = 2
  value 3  →  index   {3}       options: {} {3}         = 2

  total index sets = 3 × 2 × 2 = 12
  minus the all-empty choice     −1
  answer                       = 11   ✓ matches the sample
```

**Read it as:** each value contributes an independent menu of
`cᵥ + 1` items, the menus multiply, and exactly one combination — the
one that picks nothing anywhere — has to be thrown away.

The formula:

```
answer = (  Π  (c_v + 1) )  −  1       (mod 10⁹ + 7)
          v distinct
```

**Read it as:** multiply `occurrences-plus-one` over every distinct
value, then subtract one for the empty subsequence.

- `Π` — product over the listed index, the multiplicative twin of `Σ`
- `c_v` — how many positions in the array hold the value `v`

**The steps.**

1. Read the array into an `int[]`.
2. Shuffle then sort it, so equal values sit in one contiguous run
   (shuffling is toolkit trap 4 — it kills quicksort's worst case).
3. Sweep the sorted array. For each run of length `L`, multiply the
   running answer by `(L + 1)` modulo `10⁹ + 7`.
4. Subtract `1`, add `MOD`, take the modulo again, print.

**Invariant.** After processing the first `k` runs, `ans` equals the
number of index sets that use only values from those `k` groups,
including the empty set.

**Why the bijection is exact.** Map each valid subsequence to the
tuple `(choice for v₁, choice for v₂, …)`. It is well defined — a
valid subsequence holds at most one index per value — and injective,
since the tuple lists every chosen index. It is surjective, since any
tuple of at-most-one-index-per-value has pairwise distinct values and
so reassembles into a valid subsequence. Bijection, therefore
equality of counts. That argument is the answer to "prove it".

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        sort(a);                   // equal values become one run

        long ans = 1;
        int i = 0;
        while (i < n) {
            int j = i;
            while (j < n && a[j] == a[i]) j++;
            // pick none of this value, or exactly one of (j - i)
            ans = ans * (j - i + 1) % MOD;
            i = j;
        }
        ans = (ans - 1 + MOD) % MOD;   // drop the empty choice
        io.println(ans);
        io.flush();
    }

    // shuffle, then sort — kills quicksort worst-case input
    static void sort(int[] x) {
        Random rnd = new Random();
        for (int i = x.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = x[i]; x[i] = x[j]; x[j] = t;
        }
        Arrays.sort(x);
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

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ · n)` | `O(n)` | dead past n = 20 |
| DP over used-value set | `O(2ᵈ)` | `O(2ᵈ)` | dead past d = 20 |
| Sort + product | `O(n log n)` | `O(n)` | ~25 ms |

## 7. Gotchas

- **Subtract the empty subsequence, and do it modularly.** Write
  `(ans - 1 + MOD) % MOD`. Java's `%` keeps the dividend's sign, so
  when the product happens to be `0 (mod p)` a bare `ans - 1` prints
  `-1` and you get a wrong answer on a test you will never reproduce
  by hand.
- **Identical values at different indices are different
  subsequences.** The sample's `11` depends on it: `[1]` is counted
  twice. If you deduplicate the array first you get
  `2·2·2 − 1 = 7`, which is the answer to a different question.
- **`ans` must be `long`, but no `Math.multiplyHigh` is needed.**
  `ans < 10⁹` and the factor is `≤ n + 1 = 200 001`, so the product
  stays under `2·10¹⁴` — comfortably inside a signed `long`.
- **`xᵢ ≤ 10⁹`, so no counting array.** A `int[10⁹+1]` is 4 GB.
  Sorting is the memory-safe way to group equal values; coordinate
  compression is the other.
- **Do not reuse problem 16's two-pointer code.** Subarrays are
  contiguous, subsequences are not; the two share a name and a sample
  and nothing else.

## 8. Interview angle

- **What is probed:** do you notice that the constraint decomposes?
  The signal is the sentence "choices for different values are
  independent". Candidates who start writing a DP have not yet asked
  whether position matters — and here it does not.
- **The proof they want:** the bijection in §4. State the map, then
  argue well-defined, injective, surjective. Counting answers live or
  die on exhibiting a bijection, and interviewers ask for it because
  it is the difference between guessing the formula and knowing it.
- **The follow-up:** "now count subsequences of length exactly `k`
  with distinct values." The product collapses into a polynomial:
  the answer is the coefficient of `zᵏ` in `Π (1 + cᵥ·z)`, computed by
  a `O(d·k)` DP over the distinct values. That is the natural next
  question and it rewards having stated the product cleanly.
- **Transfers to:** LC 940 (Distinct Subsequences II) for contrast —
  it counts distinct *strings*, so identical letters must **not** be
  double-counted and the answer becomes a DP. Knowing which of the
  two conventions a problem uses is half of every counting interview.
