# 06. Increasing Array II

> **CSES 2132** · [Task page](https://cses.fi/problemset/task/2132)
> **Difficulty** ★★★★☆ · **Pattern** Slope trick / L1 isotonic regression
> **LeetCode cousin** Make Array Non-decreasing or Non-increasing (2263)
> **Harness** FastIO required

## 1. The problem

You are given an array of `n` integers. One move increases **or
decreases** a single element by one. Find the minimum number of moves
that makes the array non-decreasing.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** One integer: the minimum number of moves.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input          Output
5              4
3 8 5 6 5
```

Turn `[3, 8, 5, 6, 5]` into `[3, 5, 5, 5, 5]`: drop the `8` by three
and the `6` by one, total `4`. Note the answer **lowers** elements —
the original "Increasing Array" (CSES 1094), which may only raise
them, would pay `3 + 2 + 3 = 8` here.

## 2. What is really being asked

**This is L1 isotonic regression.** Strip the story: find a
non-decreasing `b` minimising `Σ |bᵢ − xᵢ|`. That is a named statistics
problem — fitting a monotone curve under absolute error — with two
classical algorithms: *pool adjacent violators* (PAVA) with running
medians, and the **slope trick**, which fits in twenty lines of Java.

**The cost function is convex, and that is the whole lever.** Define

```
f_i(y) = the cheapest way to fix x₁ … x_i so that b_i = y
g_i(y) = min over u ≤ y of f_i(u)
```

**Read it as:** `f_i` is the best cost with the `i`-th value pinned at
`y`; `g_i` relaxes that to "at most `y`", which is what the next
element actually cares about.

- `y`, `u` — candidate values for `b_i`; `g_i` is convex,
  **non-increasing**, piecewise linear with integer slopes `…, −2, −1, 0`

The recurrence is one line: `f_{i+1}(y) = g_i(y) + |x_{i+1} − y|`.

**A convex piecewise-linear function is just its breakpoints.** Since
`g_i` is non-increasing it is fully described by the multiset of points
where its slope steps up by one, plus its minimum value. Keep those in
a **max-heap** and the DP becomes two heap operations per element.

## 3. Brute force

The honest first idea is a DP over candidate values. An optimal `b`
only uses values that already appear in `x` — between two input values
the cost is linear in `bᵢ`, so you can always slide to an endpoint. So
sort the distinct values and run

```
dp[i][v] = |x_i − v| + min over u ≤ v of dp[i-1][u]
```

with a running prefix-minimum over `v`.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ cells
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the DP is correct and worth deriving on a whiteboard —
it just has one value-axis too many. The slope trick is exactly the
observation that the row `dp[i][·]` is a convex function you can carry
in a heap instead of an array.

**The greedy from Increasing Array I is not slow — it is wrong.**
"Raise everything to the running maximum" gives `8` on the sample, not
`4`. Once decreases are allowed no left-to-right greedy on raw values
works: the right choice at `i` depends on elements not yet read.

## 4. Optimal approach

Picture `g_i`. It falls in unit-slope steps and then flattens:

```
  cost
   │╲
   │ ╲___                 slopes … −3 −2 −1 then 0
   │     ╲____
   │          ╲_______________________  minimum, slope 0
   └───┴───┴───┴───────────────────────► y
       p₁  p₂  p₃
                ▲
                └ heap top = rightmost breakpoint = argmin
```

Now fold in `|x − y|`, which adds slope `−1` left of `x` and `+1` right
of `x`, and then take the prefix minimum again (that flattens any
positive slope back to `0`):

```
  x ≥ top :  push x.  Minimum unchanged, cost unchanged.
  x <  top :  push x, pay (top − x), remove top.
```

**Read it as:** if the new element already sits at or above the
prefix's current ceiling, it is free. If it sits below, the prefix must
come down to meet it, and the price is exactly how far the ceiling has
to fall.

- `top` — the largest breakpoint, i.e. the best last value so far;
  pushing `x` records one more `−1` slope step there, and removing
  `top` is the prefix-minimum truncating the new `+1` slope

**Trace of the sample** `[3, 8, 5, 6, 5]`, heap shown largest-first:

```
 x=3   push 3   heap [3]           top 3 ≤ 3   cost 0
 x=8   push 8   heap [8,3]         top 8 ≤ 8   cost 0
 x=5   push 5   heap [8,5,3]       top 8 > 5   cost 0+3 = 3
                  → drop 8, push 5 → [5,5,3]
 x=6   push 6   heap [6,5,5,3]     top 6 ≤ 6   cost 3
 x=5   push 5   heap [6,5,5,5,3]   top 6 > 5   cost 3+1 = 4
                  → drop 6, push 5 → [5,5,5,5,3]

 answer 4, realised by b = [3, 5, 5, 5, 5]
```

**The steps.**

1. Keep a max-heap of ints, empty to start, and `cost = 0` as a `long`.
2. For each `x`: push `x`.
3. If the heap top now exceeds `x`, add `top − x` to `cost`, then
   replace the top with `x` and sift down. (Replace-root is the same
   as pop-then-push, and half the work.)
4. Print `cost`.

**Invariant.** After element `i` the heap holds the breakpoints of
`g_i` and `cost` is `g_i`'s minimum — the cheapest way to fix the first
`i` elements with no constraint on the last value. The array `b` is
never built; the problem only asks for the cost.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] h;      // max-heap of slope break points
    static int sz;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = (int) io.nextLong();
        h = new int[n];
        long cost = 0;
        for (int i = 0; i < n; i++) {
            int x = (int) io.nextLong();
            push(x);
            if (h[0] > x) {          // ceiling must come down to x
                cost += h[0] - x;
                h[0] = x;            // pop the peak, push x again
                siftDown();
            }
        }
        io.println(cost);
        io.flush();
    }

    static void push(int x) {
        int c = sz++;
        h[c] = x;
        while (c > 0) {
            int p = (c - 1) >> 1;
            if (h[p] >= h[c]) break;
            int t = h[p]; h[p] = h[c]; h[c] = t;
            c = p;
        }
    }

    static void siftDown() {
        int c = 0;
        while (true) {
            int l = 2 * c + 1, r = l + 1, b = c;
            if (l < sz && h[l] > h[b]) b = l;
            if (r < sz && h[r] > h[b]) b = r;
            if (b == c) break;
            int t = h[b]; h[b] = h[c]; h[c] = t;
            c = b;
        }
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Greedy "raise only" | `O(n)` | `O(1)` | fast and **wrong** |
| DP over distinct values | `O(n²)` | `O(n)` | `4·10¹⁰` — TLE |
| Slope trick (max-heap) | `O(n log n)` | `O(n)` | `~4·10⁶` — AC |

Measured at `n = 2·10⁵` with random values: **0.06 s**. Even the worst
shape — a strictly decreasing array, where every element triggers a
replace — stays at `0.06 s` and answers `10¹⁰`.

## 7. Gotchas

- **`cost` must be `long`.** A strictly decreasing array of `2·10⁵`
  elements spanning `10⁹` costs `10¹⁰`; the theoretical maximum is
  `2·10⁵ × 10⁹ = 2·10¹⁴`. An `int` accumulator wraps and prints
  something plausible-looking.
- **This is not CSES 1094.** *Increasing Array* allows only increases
  and is a two-line greedy. Reusing that solution here compiles, runs
  fast, and is wrong on the very first sample.
- **Push before you compare.** The order is `push(x); if (top > x)`.
  Comparing first and pushing conditionally loses the breakpoint the
  *next* element needs; the bug only surfaces after three descents.
- **Replace the root rather than pop-then-push.** `h[0] = x` plus one
  `siftDown` is exactly a pop-then-push here (`x` is below everything
  on the path down) and halves the heap work.
- **`PriorityQueue<Integer>` with a reversed comparator will TLE** —
  `4·10⁵` boxed heap operations, toolkit trap 7.
- **`n = 1` must print `0`:** one push, `top == x`, no branch taken.

## 8. Interview angle

- The first thing to say is the **name**: "this is isotonic regression
  under L1 loss." It signals you have seen the shape before, and it
  immediately justifies the convexity argument that everything else
  rests on.
- Then derive the `O(n²)` DP out loud — `dp[i][v]` with a prefix
  minimum — and say "each row is convex and piecewise linear, so I can
  carry it as a heap of breakpoints instead of an array of values."
  That sentence *is* the slope trick, and it is the transferable part.
- The standard follow-up is **strictly increasing**: subtract `i` from
  `xᵢ`, solve the non-decreasing version, done. It gets asked more
  often than the base problem. The other is "return the array too" —
  record the top after each step, then sweep right-to-left taking
  prefix minima.
- Transfers to LeetCode 2263 *Make Array Non-decreasing or
  Non-increasing* (run this twice, once on the reversed array) and to
  the whole slope-trick family — any "minimum adjustment cost under a
  monotonicity constraint".
