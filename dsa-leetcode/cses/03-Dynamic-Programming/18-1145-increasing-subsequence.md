# 18. Increasing Subsequence

> **CSES 1145** · [Task page](https://cses.fi/problemset/task/1145)
> **Difficulty** ★★★☆☆ · **Pattern** LIS by patience binary search
> **LeetCode cousin** Longest Increasing Subsequence — LC 300
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

Given an array of `n` integers, find the length of its longest
**strictly increasing subsequence**. A subsequence is what is left
after deleting any set of elements; the survivors keep their original
order. Only the length is wanted, not the subsequence itself.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** One integer — the LIS length.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
7 3 5 3 6 2 9 8

Output:
4
```

`3 5 6 9` is increasing and has length 4 (so does `3 5 6 8`). No
length-5 increasing subsequence exists — the array only has four
values that can be chained upward.

## 2. What is really being asked

**This is the textbook LIS**, strict variant, length-only. Name it out
loud in an interview: "longest increasing subsequence, and at
`n = 2·10⁵` the `O(n²)` DP is dead, so I want the `O(n log n)`
patience-sorting form."

**The reframe that makes `n log n` possible.** Stop asking "what is
the best subsequence ending at index `i`" and start asking "for each
achievable length `k`, what is the **smallest possible last element**
of an increasing subsequence of length `k`?" Call that `tails[k]`.

**`tails` is automatically sorted.** A length-4 chain contains a
length-3 prefix whose tail is smaller, so `tails[3] < tails[4]`. Sorted
means binary-searchable, and that is where the `log n` comes from.
Greedy plus binary search replaces the inner `O(n)` scan.

**Nothing is ever un-done.** Overwriting `tails[k]` with a smaller
value can only help future elements, and it never shortens what is
already achievable. That monotone-improvement argument is the entire
correctness proof.

## 3. Brute force

**The honest first idea.** The `O(n²)` DP, which you should still
state first because the interviewer wants to see the state definition:

| Piece | Definition |
|---|---|
| State | `dp[i]` = LIS length **ending exactly at** index `i` |
| Transition | `dp[i] = 1 + max{dp[j] : j < i and x[j] < x[i]}` |
| Base case | `dp[i] = 1` (the element alone, when no `j` qualifies) |
| Answer | `max dp[i]` over all `i` |
| Order | left to right, `i = 0 … n−1` |

Filled in for the sample:

```
i      0    1    2    3    4    5    6    7
x      7    3    5    3    6    2    9    8
dp     1    1    2    1    3    1    4    4
```

`dp[6] = 4` because index 6 (value 9) extends `dp[4] = 3` at value 6.
The maximum, `4`, is the answer.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

A truly naive variant — enumerate all `2ⁿ` subsequences and test each
— is not worth writing down past `n = 25`.

## 4. Optimal approach

**The DP, restated for the fast form:**

| Piece | Definition |
|---|---|
| State | `tails[k]` = smallest tail over all chains of length `k+1` |
| Transition | first `k` with `tails[k] ≥ x` ⇒ `tails[k] = x` |
| Base case | `len = 0`, `tails` empty |
| Answer | `len`, the number of live entries — no single cell |
| Order | one left-to-right pass over the input |

**Read it as:** each new element either extends the best chain by one
(when it is bigger than every tail) or improves one existing tail by
replacing the first tail that is not smaller than it.

**The card-game picture.** Deal the values onto piles; a value goes on
the leftmost pile whose top is `≥` it, otherwise it starts a new pile
on the right. The number of piles is the LIS length.

```
x = 7   7 │                          piles: 1
x = 3   3 │                  (3 replaces 7 on pile 0)
x = 5   3 │ 5 │                      piles: 2
x = 3   3 │ 5 │        (3 lands on pile 0 again, no growth)
x = 6   3 │ 5 │ 6 │                  piles: 3
x = 2   2 │ 5 │ 6 │      (2 improves pile 0's top)
x = 9   2 │ 5 │ 6 │ 9 │              piles: 4
x = 8   2 │ 5 │ 6 │ 8 │  (8 improves pile 3's top)
                                     answer = 4
```

**The same thing as the `tails` array,** which is what the code keeps:

```
step  x   tails[0..len-1]   len   action
  1   7   7                  1    extend
  2   3   3                  1    replace index 0
  3   5   3 5                2    extend
  4   3   3 5                2    replace index 0
  5   6   3 5 6              3    extend
  6   2   2 5 6              3    replace index 0
  7   9   2 5 6 9            4    extend
  8   8   2 5 6 8            4    replace index 3
```

The steps:

1. Keep `tails` as a plain `int[]` and an integer `len`.
2. For each `x`, binary-search the **lower bound**: the first index
   whose tail is `≥ x`.
3. Write `x` there. If that index equals `len`, the chain got longer,
   so `len++`.
4. Print `len`.

**Invariant.** After processing a prefix, `tails[0 … len−1]` is
strictly increasing and `tails[k]` is the minimum achievable tail of
any increasing subsequence of length `k+1` within that prefix.

**Warning about `tails`.** It is *not* an LIS. After step 8 it holds
`2 5 6 8`, which is not a subsequence of the input in that order. Only
its **length** is meaningful. Reconstruction needs a parent array.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] tails = new int[n];  // tails[k]: best tail, len k+1
        int len = 0;
        for (int i = 0; i < n; i++) {
            int x = io.nextInt();
            int lo = 0, hi = len;  // lower bound: first tail >= x
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tails[mid] < x) lo = mid + 1;
                else hi = mid;
            }
            tails[lo] = x;         // replace, or extend if lo == len
            if (lo == len) len++;
        }
        io.println(len);
        io.flush();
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
| Enumerate subsequences | `O(2ⁿ · n)` | `O(n)` | hopeless past n=25 |
| Pairwise DP | `O(n²)` | `O(n)` | ~200 s, TLE |
| Patience + binary search | `O(n log n)` | `O(n)` | ~0.05 s, AC |

`2·10⁵ × 18 ≈ 3.6·10⁶` comparisons, all on one `int[]` that fits in
L2 cache. This is one of the fastest AC solutions in the section.

## 7. Gotchas

- **Strict versus non-decreasing is one character.** Strict LIS uses
  lower bound (`tails[mid] < x`); allowing equal elements needs upper
  bound (`tails[mid] <= x`). CSES 1145 wants **strict** — get this
  wrong and `1 1 1` prints `3` instead of `1`.
- **`Arrays.binarySearch` is a trap.** It returns an unspecified index
  among duplicates and an encoded insertion point otherwise. Hand-roll
  the lower bound; it is five lines and has no surprises.
- **`(lo + hi) >>> 1`, not `(lo + hi) / 2`.** Here `len ≤ 2·10⁵` so it
  cannot overflow, but the unsigned shift is the habit you want when
  the bounds are `10⁹`.
- **`tails` is not the answer subsequence** — see the warning in §4.
  If asked to print the actual chain, store `pos[i] = lo` for each
  element plus a parent pointer, then walk backwards from the last
  element that achieved `len − 1`.
- **`n = 1`** prints `1`; the loop extends once and stops. No special
  case is needed, but check it before submitting.

## 8. Interview angle

- Interviewers use LIS to see whether you can **move from a quadratic
  DP to a greedy plus binary search** and justify it. Always present
  the `O(n²)` state first, then say why `tails` is sorted.
- The standard follow-up is **"now print one actual LIS"**, which
  breaks anyone who memorised only the `tails` loop. The second is
  **"count the LIS"**, which needs a Fenwick tree over values — that
  is exactly problem 23 in this folder, Increasing Subsequence II.
- A third angle: **longest non-decreasing**, or **longest decreasing**
  (reverse the array, or negate the values). Say which comparison flips
  rather than rewriting the loop from scratch.
- Transfers to LC 300, LC 354 Russian Doll Envelopes (sort then LIS,
  with the tie-break trick), and LC 1671 Minimum Removals to Make a
  Mountain Array (LIS from both ends).
