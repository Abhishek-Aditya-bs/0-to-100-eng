# 35. Maximum Subarray Sum II

> **CSES 1644** · [Task page](https://cses.fi/problemset/task/1644)
> **Difficulty** ★★★★☆ · **Pattern** Prefix sums + monotonic deque min
> **LeetCode cousin** Constrained Subsequence Sum (LC 1425) and
> Sliding Window Maximum (LC 239) welded together
> **Harness** FastIO required

---

## 1. The problem

Given an array of `n` integers, find the maximum sum of a contiguous
subarray whose **length is between `a` and `b`**, inclusive. Values
may be negative, so you cannot simply take everything.

**Input.** First line: `n`, `a`, `b`. Second line: `x₁ … xₙ`.

**Output.** One integer — the largest achievable sum.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |
| `xᵢ` | `−10⁹ ≤ xᵢ ≤ 10⁹` — **negatives allowed** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
8 1 2
-1 3 -2 5 3 -5 2 2

Output
8
```

Lengths `1` and `2` are allowed, and `5 + 3 = 8` is the best pair. No
single element beats it, and longer runs are forbidden.

---

## 2. What is really being asked

**Kadane dies the moment a length window appears.** Maximum Subarray
Sum I (CSES 1643) is one line of Kadane because "extend or restart" is
a complete state. Add "length between `a` and `b`" and it is not: you
would have to carry the current length too, and the restart decision
stops being local.

**So go back to prefix sums.** With `P₀ = 0` and `Pⱼ = x₁ + … + xⱼ`,
the sum of `x[i+1 … j]` is `Pⱼ − Pᵢ`, and the length is `j − i`. The
constraint `a ≤ j − i ≤ b` becomes a constraint on `i`:

```
best(j) = P[j] − min{ P[i] : j−b ≤ i ≤ j−a }
```

**Read it as:** fix the right end `j`; the best subarray ending there
is the one whose left prefix sum is smallest, among the left ends the
length rule still allows.

- `Pⱼ` — the sum of the first `j` elements
- `j−b … j−a` — the legal left ends: at least `a` back, at most `b`
  back. A window into the prefix array, of width `b − a + 1`

**And that window slides.** As `j` grows by one, the legal range for
`i` shifts right by exactly one — one index enters, at most one
leaves. "Minimum of a sliding window" has a standard `O(1)`-amortised
answer: the **monotonic deque**. That is the whole problem.

---

## 3. Brute force

**Said out loud.** "Prefix sums, then for each right end `j` scan the
`b − a + 1` legal left ends and take the smallest `Pᵢ`." Correct, and
it is exactly the optimal algorithm with the minimum recomputed from
scratch every step.

**Cost.** Time `O(n·(b − a + 1))`, space `O(n)`.

```
worst case a = 1, b = n:
n = 2·10⁵  ⇒  n·n = 4·10¹⁰ comparisons
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** when the allowed length range is wide, the rescan is
quadratic — forty billion comparisons, four hundred seconds, four
hundred times the budget.

- `b − a + 1` — the width of the window of legal left ends; it is `n`
  in the worst case and `1` when `a == b`

**The `a == b` case is a trap for optimism.** At a fixed length a
plain running sum is already `O(n)` — but that does not generalise,
and the tests include wide ranges.

---

## 4. Optimal approach

Keep a deque of **indices into the prefix array**, holding only those
that could ever be the window minimum: their `P` values increase from
head to tail. The head is always the current window's minimum.

```
 x =   -1    3   -2    5    3   -5    2    2      a=1, b=2
 idx    1    2    3    4    5    6    7    8
 P  = 0   -1    2    0    5    8    3    5    7
      0    1    2    3    4    5    6    7    8   ← index of P

 right end j = 5, legal left ends i ∈ [5−2, 5−1] = [3, 4]
     P[3] = 0     P[4] = 5     min = P[3] = 0
     candidate  = P[5] − 0 = 8 − 0 = 8      ← x[4..5] = 5+3
```

```
 the deque, head → tail, P values strictly increasing
 ┌──────┬──────┬──────┐
 │  i₁  │  i₂  │  i₃  │     P[i₁] < P[i₂] < P[i₃]
 └──────┴──────┴──────┘
    ▲                ▲
   head             tail
 window minimum   newest eligible index

 push i:  pop from the tail while P[tail] ≥ P[i]  — those can
          never win again: i is newer AND no larger
 query :  evict from the head while head < j − b  — expired
```

**The steps.**

1. Build `P[0 … n]` in `long`.
2. For `j = a … n` (shorter prefixes have no legal left end):
3. The newly eligible left end is `j − a`. Pop the tail while its `P`
   is `≥ P[j − a]`, then push `j − a`.
4. Evict the head while `head < j − b` — it has fallen out of range.
5. `best = max(best, P[j] − P[deque.head])`.
6. Print `best`.

**Invariant.** After steps 3-4 the deque holds exactly the indices in
`[j−b, j−a]` that are not dominated — no later index in the window has
a `P` value less than or equal to theirs. Their `P` values increase
from head to tail, so the head is the window minimum.

**Why popping the tail is safe.** If `i < i′` and `P[i] ≥ P[i′]`, then
`i′` is both newer (it stays in the window at least as long) and no
worse (its `P` is no larger). Whatever future `j` might have wanted
`i` for, `i′` serves at least as well. `i` can be discarded forever.

**Why it is linear.** Every index is pushed once and popped once, so
the total work in the two `while` loops across the whole run is `2n` —
amortised `O(1)` per element, even though a single step can pop many.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), a = io.nextInt(), b = io.nextInt();

        long[] p = new long[n + 1];       // prefix sums, must be long
        for (int i = 1; i <= n; i++) p[i] = p[i - 1] + io.nextInt();

        int[] dq = new int[n + 2];        // indices into p
        int head = 0, tail = 0;
        long best = Long.MIN_VALUE;       // answer may be negative

        for (int j = a; j <= n; j++) {
            int in = j - a;               // newly legal left end
            // drop tail indices that can never be the minimum
            while (tail > head && p[dq[tail - 1]] >= p[in]) tail--;
            dq[tail++] = in;
            // drop head indices that fell out of the window
            while (dq[head] < j - b) head++;
            long cand = p[j] - p[dq[head]];
            if (cand > best) best = cand;
        }

        io.println(best);
        io.flush();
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
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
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

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Kadane | `O(n)` | `O(1)` | **Wrong** — ignores length |
| Rescan the window | `O(n·(b−a))` | `O(n)` | TLE (~400 s) |
| Prefix + `TreeMap` | `O(n log n)` | `O(n)` | Passes, boxes |
| **Prefix + deque** | `O(n)` | `O(n)` | **Accepted**, best |

---

## 7. Gotchas

- **Initialise the answer to `Long.MIN_VALUE`, never `0`.** With
  `a = b = 1` and every value negative, the true answer is negative;
  starting at `0` silently reports the empty subarray, which is not
  legal here because `a ≥ 1`.
- **Prefix sums must be `long`.** `2·10⁵` values of `10⁹` reach
  `2·10¹⁴`. Toolkit trap 3, and the difference of two `int` prefixes
  is wrong in both directions.
- **The deque stores indices, not values.** You need the index to test
  `dq[head] < j − b` for expiry. Storing `P` values alone makes the
  eviction step impossible.
- **`j` starts at `a`, not at `1`.** For `j < a` there is no legal
  left end at all; starting the loop at `1` pushes index `j − a < 0`
  and throws `ArrayIndexOutOfBoundsException`.
- **Push before you evict.** The pushed index `j − a` always lies in
  `[j−b, j−a]` because `a ≤ b`, so the deque is never empty when you
  read the head; evicting first can empty it on the first step. Pop
  the tail on `≥` rather than `>` so the deque stays strictly
  increasing and matches the invariant you just stated.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you notice that the added
  constraint destroys Kadane and can say *why* — "Kadane's state is
  'best ending here', which has no room for a length" — before
  reaching for the replacement. Naming what broke is the senior move.
- **The follow-up they ask next.** "Only an upper bound on the length,
  no lower bound." Same code with `a = 1`. Or "only a lower bound" —
  then the window becomes a prefix and a running minimum replaces the
  deque entirely, no data structure needed.
- **The structure question.** "Why a deque and not a heap?" A heap
  gives the minimum but cannot cheaply delete an *expired* element —
  you would need lazy deletion and settle for `O(n log n)`. Domination
  lets the deque delete eagerly, so it stays `O(n)`.
- **Where the pattern transfers.** LC 239 (sliding window maximum, the
  pure form), LC 862 (shortest subarray with sum ≥ k — the same deque
  on prefix sums), LC 1425, LC 1696, and every DP whose transition is
  "max or min over a window of earlier states".
