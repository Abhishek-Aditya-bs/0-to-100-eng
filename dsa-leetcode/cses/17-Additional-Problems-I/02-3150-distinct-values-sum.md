# 02. Distinct Values Sum

> **CSES 3150** · [Task page](https://cses.fi/problemset/task/3150)
> **Difficulty** ★★★☆☆ · **Pattern** Per-element contribution counting
> **LeetCode cousin** Total Appeal of A String (2262)
> **Harness** FastIO required

---

## 1. The problem

Let `d(a, b)` be the number of **distinct** values in the subarray
`x_a … x_b`. Sum `d(a, b)` over every one of the `n(n+1)/2` subarrays
and print the total.

**Input** — line 1: `n`. Line 2: `n` integers `x_1 … x_n`.

**Output** — one integer, the sum.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x_i` | `1 ≤ x_i ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5            29
1 2 3 1 1
```

There are 15 subarrays: 6 of them hold 1 distinct value, 4 hold 2, and
5 hold 3. So the sum is `6·1 + 4·2 + 5·3 = 29`.

---

## 2. What is really being asked

**Classify it first: this is a counting problem, not a range-query
problem.** "Distinct values" pulls your mind toward [05 — Range
Queries] and its Distinct Values Queries (CSES 1076), a BIT over
last-occurrence positions. That machinery answers *one* interval per
query; here you are asked about **all** intervals at once. The right
home is [16 — Counting Problems].

**The reframe that solves it: swap the order of summation.** Instead
of "for each subarray, count its distinct values", ask "for each
element, how many subarrays count it?" Same total, but the second
question has an `O(1)` answer per element.

**Make each value counted exactly once per subarray.** A value may
appear many times inside a subarray, so pick a canonical
representative: **the leftmost occurrence inside that subarray**. Then
`d(a, b)` equals the number of positions `i ∈ [a, b]` that are the
first occurrence of `x_i` inside `[a, b]`.

**Read the constraint as the hint.** `n²/2 = 2·10¹⁰` subarrays means
you cannot even *enumerate* what you are summing over. Any accepted
solution never looks at a subarray.

---

## 3. Brute force

**The honest first idea.** Fix the left end `a`, sweep `b` rightward,
and keep a running count: mark values in a `seen` set, increment the
count when a value is new, and add the running count to the answer at
every `b`. That is `O(1)` amortised per subarray, which is the best any
enumerating solution can do.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n(n+1)/2 ≈ 2 × 10¹⁰ subarrays
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** even at one operation per subarray you are 200× over
budget, so the number of subarrays — not the work per subarray — is the
thing that must disappear from the complexity.

- `n(n+1)/2` — the count of subarrays `1 ≤ a ≤ b ≤ n`

**Two plausible upgrades that still fail.** Mo's algorithm moves
between intervals in `O(√n)` amortised, and the BIT-over-last-
occurrence sweep from CSES 1076 answers one `d(a, b)` in `O(log n)`.
Both are per-interval costs, and there are `2·10¹⁰` intervals. They are
the right tools for the *query* version and the wrong tools for the
*sum* version — naming that out loud is half the interview.

---

## 4. Optimal approach

Let `prev[i]` be the largest index `j < i` with `x_j = x_i`, or `0`
when `x_i` has not appeared before (1-indexed).

**Element `i` is counted in `d(a, b)` exactly when it is the leftmost
copy of its value inside `[a, b]`.** That happens precisely when the
subarray contains `i` but not `prev[i]`:

```
        1   2   3   4   5     ← positions
   x =  1   2   3   1   1

  focus on i = 4  (value 1; the previous 1 sits at p = 1)

        a must land in here     b must land in here
             ┌─────────┐            ┌───────┐
        1     2   3   4            4   5
        p             i            i
             └─ 3 ways ┘            └ 2 ways┘

  every such (a, b) is a subarray where position 4 is the
  leftmost 1  ⇒  contribution 3 × 2 = 6
```

**Read it as:** `a` may start anywhere strictly after the previous copy
and at or before `i`; `b` may end anywhere from `i` to `n`. The two
choices are independent, so multiply them.

- `prev[i]` — index of the previous equal value, `0` if none
- `i - prev[i]` — number of legal left ends
- `n - i + 1` — number of legal right ends

**The formula.**

```
answer = Σ over i = 1..n  of  (i - prev[i]) · (n - i + 1)
```

**Read it as:** every position pays for the subarrays in which it is
the first sighting of its value; summing those payments counts every
(subarray, distinct value) pair exactly once.

- `Σ` — sum over all positions `i`

**The full trace on the sample**, `x = 1 2 3 1 1`:

| `i` | `x_i` | `prev[i]` | left × right | pays |
|---|---|---|---|---|
| 1 | 1 | 0 | `1 × 5` | 5 |
| 2 | 2 | 0 | `2 × 4` | 8 |
| 3 | 3 | 0 | `3 × 3` | 9 |
| 4 | 1 | 1 | `3 × 2` | 6 |
| 5 | 1 | 4 | `1 × 1` | 1 |

`5 + 8 + 9 + 6 + 1 = 29`. Matches the sample.

**Computing `prev` without a HashMap.** Values reach `10⁹`, so no
direct array indexing. Pack each element as `value << 18 | index` into
a `long`, sort once, and read off groups: inside a group the packed
order is value-then-index, so the predecessor in the sorted array *is*
`prev`. This is trap 4 and trap 6 of 00-Java-Toolkit.md handled at
once — primitives only, no boxing.

**Invariant.** After the loop reaches position `i`, `ans` counts
exactly those (subarray, distinct value) pairs whose leftmost
representative lies in `1…i`. At `i = n` that is every pair, once.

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
        long[] p = new long[n];            // value << 18 | index
        for (int i = 0; i < n; i++) {
            p[i] = ((long) io.nextInt() << 18) | i;
        }
        shuffle(p);                        // beat quicksort's worst
        Arrays.sort(p);

        int mask = (1 << 18) - 1;          // 2^18 > 2·10^5 indices
        int[] prev = new int[n];           // -1 = value is new
        for (int i = 0; i < n; i++) {
            int idx = (int) (p[i] & mask);
            long val = p[i] >>> 18;
            prev[idx] = (i > 0 && (p[i - 1] >>> 18) == val)
                    ? (int) (p[i - 1] & mask)
                    : -1;
        }

        long ans = 0;                      // up to ~1.3·10^15
        for (int i = 0; i < n; i++) {
            ans += (long) (i - prev[i]) * (n - i);
        }
        io.println(ans);
        io.flush();
    }

    static void shuffle(long[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Sweep every subarray | `O(n²)` | `O(n)` | ~200 s, TLE |
| BIT per interval | `O(n² log n)` | `O(n)` | far worse |
| Contribution + sort | `O(n log n)` | `O(n)` | ~0.1 s, AC |

The `log n` is only the sort that builds `prev`. With values already
small enough to index an array, the whole thing is `O(n)`.

---

## 7. Gotchas

- **The answer overflows `int` badly.** All-distinct input gives
  `Σ i·(n-i+1) ≈ n³/6 ≈ 1.3·10¹⁵` — six orders of magnitude past
  `int`. Make `ans` a `long` *and* cast inside the product:
  `(long)(i - prev[i]) * (n - i)`, not `(long)((i-prev[i]) * (n-i))`.
- **`prev[i]` is the previous equal value, not the previous smaller
  one.** The monotonic-stack reflex (previous-smaller-element) is the
  wrong neighbour here; this one needs equality.
- **Pick leftmost as the representative and stay consistent.**
  Rightmost works too (swap in `nxt[i] - i`), but mixing the two
  double-counts.
- **`1 << 18 = 262144 > 2·10⁵`.** Shifting by 17 silently corrupts the
  top indices; 18 is the tight fit.
- **Shuffle before `Arrays.sort(long[])`** — dual-pivot quicksort on
  primitives has an adversarial `O(n²)` case (trap 4).
- **`n = 1` must print `1`**, not `0`.

---

## 8. Interview angle

- **The probe is whether you can flip the summation order.** "Sum a
  property over all subarrays" almost never means "visit all
  subarrays"; it means "find each element's contribution". Say that
  sentence first and the rest is bookkeeping.
- **The follow-up is the query version.** "Now answer `q` queries
  `d(a, b)`." Different algorithm: offline sort by `b` plus a BIT
  holding a `1` at each value's last occurrence, or a persistent
  segment tree online. Knowing these are *not* the same problem is the
  point of the pair.
- **The second follow-up swaps the statistic.** Sum of `min`, `max`,
  or `max - min` over all subarrays: same contribution frame, but the
  neighbour becomes previous/next *smaller* element via a monotonic
  stack.
- **Transfers to** LeetCode 2262 (Total Appeal of A String — literally
  this problem on a string), 828 (Count Unique Characters of All
  Substrings), 907 (Sum of Subarray Minimums — the monotonic-stack
  sibling).
