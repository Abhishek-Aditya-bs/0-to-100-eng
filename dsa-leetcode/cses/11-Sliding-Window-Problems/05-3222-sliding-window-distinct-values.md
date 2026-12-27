# 05. Sliding Window Distinct Values

> **CSES 3222** · [Task page](https://cses.fi/problemset/task/3222)
> **Difficulty** ★★☆☆☆ · **Pattern** Counter window, 0↔1 transitions
> **LeetCode cousin** Distinct Numbers in Each Subarray (LC 1852)
> **Harness** FastIO required — `n` values in, `n−k+1` values out

---

## 1. The problem

Given an array of `n` integers, slide a window of exactly `k` elements
left to right and report, for each window, how many **distinct** values
it contains.

**Input.** Line 1: `n` and `k`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** `n − k + 1` values: the number of distinct values in each
window, left to right.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input                   Output
8 3                     3 2 3 2 2 1
1 2 3 2 5 2 2 2
```

The six windows are `[1,2,3] [2,3,2] [3,2,5] [2,5,2] [5,2,2] [2,2,2]`,
holding `3, 2, 3, 2, 2, 1` distinct values.

---

## 2. What is really being asked

**"Distinct count" is a multiset query wearing a costume.** The window
is a multiset. Distinct count is "how many keys have a non-zero
multiplicity". A multiset *does* support deletion, so unlike OR in
problem 04 this aggregate slides in `O(1)` — you just have to maintain
the right thing.

**The trick is watching the transitions, not the counts.** Do not
recount the table. `distinct` changes by exactly `+1` when some count
goes `0 → 1`, and by exactly `−1` when some count goes `1 → 0`. Every
other increment or decrement leaves it alone. Two comparisons per step
and you are done.

**The window invariant.** After index `i`, `cnt[r]` is the number of
occurrences of value-rank `r` in `v[i−k+1 … i]`, and `distinct` is the
number of ranks with `cnt[r] > 0`.

**The shape.** Fixed-size window backed by a **multiset / counter**.
It is not a shrinking two-pointer — `k` is fixed and there is no
predicate to satisfy — and not a two-heap order-statistic window,
because a count is not a rank.

**The second half of the problem is the array `cnt` itself.** Values
reach `10⁹` but there are at most `2·10⁵` of them, so coordinate-
compress to ranks `0 … m−1` and `cnt` becomes a flat `int[m]`. That is
toolkit trap 6 applied literally: a `HashMap<Integer,Integer>` in this
loop runs at ~10⁷ ops/s and costs you the constant factor for nothing.

---

## 3. Brute force

Out loud: "for each window, drop its `k` elements into a `HashSet` and
read off the size."

**Cost.** Time `O(n · k)` hash operations, space `O(k)`.

```
n = 2·10⁵, k = 10⁵
(n − k + 1) · k ≈ 10⁵ × 10⁵ = 10¹⁰ hash inserts
Boxed Java does ~10⁷ such ops/s  ⇒  ~1000 s  ⇒  TLE (limit 1.00 s)
```

Even the "clever" repair — keep the set and rebuild only when the
departing element might have been unique — does not help, because you
cannot tell whether it was unique without a count. Counting is the
whole idea; go straight there.

---

## 4. Optimal approach

Keep a count per distinct value. Bump the arrival, drop the departure,
and watch only the two transitions that move `distinct`.

```
v = [1, 2, 3, 2, 5, 2, 2, 2]        k = 3

 i  in  out  cnt after the step      distinct  emit
 ─  ──  ───  ────────────────────    ────────  ────
 2   3   –   {1:1, 2:1, 3:1}             3       3
 3   2   1   {2:2, 3:1}                  2       2   1:1→0
 4   5   2   {2:1, 3:1, 5:1}             3       3   5:0→1
 5   2   3   {2:2, 5:1}                  2       2   3:1→0
 6   2   2   {2:2, 5:1}                  2       2   no 0↔1
 7   2   5   {2:3}                       1       1   5:1→0

output: 3 2 3 2 2 1
```

Look at row `i = 6`: one `2` arrives and one `2` leaves, the count goes
`2 → 3 → 2`, and `distinct` never moves. That row is why the naive
"rebuild on every slide" is pure waste.

**Steps.**

1. **Compress.** Copy the array, shuffle, sort, dedupe in place, then
   `Arrays.binarySearch` each original value to get its rank. `O(n log
   n)` once.
2. Allocate `cnt = new int[m]`, set `distinct = 0`.
3. Sweep `i`. Post-increment `cnt[r[i]]`; if it *was* `0`, `distinct++`.
4. If `i ≥ k`, pre-decrement `cnt[r[i−k]]`; if it *became* `0`,
   `distinct--`.
5. If `i ≥ k−1`, emit `distinct`.

**Why the shuffle.** `Arrays.sort(int[])` is dual-pivot quicksort with
an adversarial `O(n²)` worst case (toolkit trap 4). One Fisher-Yates
pass before the sort destroys any crafted ordering for free.

**No deque here.** The monotonic deque of problem 02 exists to track
*candidates* for a non-invertible extreme. A counter has no candidates
— every element contributes independently and removal is exact — so
reaching for a deque is the classic pattern-matching error.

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
        int n = io.nextInt(), k = io.nextInt();
        int[] v = new int[n];
        for (int i = 0; i < n; i++) v[i] = io.nextInt();

        int[] s = v.clone();
        shuffleSort(s);              // kills the quicksort worst case
        int m = 0;                   // dedupe in place -> s[0..m)
        for (int i = 0; i < n; i++)
            if (i == 0 || s[i] != s[i - 1]) s[m++] = s[i];
        int[] r = new int[n];        // r[i] = rank of v[i] in s
        for (int i = 0; i < n; i++)
            r[i] = Arrays.binarySearch(s, 0, m, v[i]);

        int[] cnt = new int[m];
        int distinct = 0;
        for (int i = 0; i < n; i++) {
            if (cnt[r[i]]++ == 0) distinct++;          // 0 -> 1
            if (i >= k && --cnt[r[i - k]] == 0) distinct--;  // 1 -> 0
            if (i >= k - 1) {
                if (i > k - 1) io.print(' ');
                io.print(distinct);
            }
        }
        io.println();
        io.flush();
    }

    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
    }

    // ---- 00-Java-Toolkit FastIO (trimmed to what is used) ----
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

        void print(Object o)   { sb.append(o); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| `HashSet` per window | `O(n·k)` | `O(k)` | `10¹⁰` boxed ops — TLE |
| `HashMap` counter | `O(n)` boxed | `O(k)` | passes, ~10× slower |
| Compress + `int[]` | `O(n log n)` | `O(n)` | ~0.25 s — accepted |

---

## 7. Gotchas

- **`cnt[r[i]]++ == 0` is a post-increment test.** It asks "was it
  zero *before* I added?" Writing `++cnt[...] == 1` is equivalent;
  writing `cnt[...]++ == 1` is a silent off-by-one.
- **`--cnt[r[i-k]] == 0` is a pre-decrement test.** It asks "did it
  become zero?" The two lines use opposite operators on purpose —
  this is the single most common bug in the pattern.
- **Add before you remove.** If you removed first, a window of `k = 1`
  would briefly hold `−1` occurrences of a value. The order in the
  loop is deliberate.
- **Compress, do not hash.** `HashMap<Integer,Integer>` boxes both key
  and value on every touch (toolkit trap 6) and turns a 0.25 s
  solution into a 2 s one.
- **Shuffle before `Arrays.sort(int[])`** — trap 4. Without it a
  crafted input can drive dual-pivot quicksort to `O(n²)`.
- **One flush, at the end.** `n − k + 1` can be `2·10⁵`; a
  `System.out.println` per window is trap 2 and is a guaranteed TLE
  on its own.

---

## 8. Interview angle

- The interviewer is checking whether you maintain **incremental
  state** or recompute. Say the transition rule out loud: *"distinct
  only moves on a 0→1 or a 1→0"*. That one sentence is the answer.
- **Expected follow-up:** "now make `k` variable — find the longest
  window with at most `K` distinct values." That flips the shape to
  the **shrinking two-pointer**: grow right, and while
  `distinct > K` shrink left. Same counter, different control flow —
  LC 340 and LC 3.
- **Second follow-up:** "answer `q` arbitrary `[l, r]` ranges
  offline." That is Mo's algorithm in `O((n + q)√n)`, and this exact
  counter with the same two transitions is its add/remove primitive.
- **Transfers to** LC 1852 Distinct Numbers in Each Subarray, LC 3
  Longest Substring Without Repeating Characters, LC 340 Longest
  Substring with At Most K Distinct Characters, and LC 992 Subarrays
  with K Different Integers.
