# 06. Movie Festival

> **CSES 1629** · [Task page](https://cses.fi/problemset/task/1629)
> **Difficulty** ★★★☆☆ · **Pattern** Interval scheduling, earliest end
> **LeetCode cousin** Non-overlapping Intervals (LC 435) — the same
> greedy, counting what you throw away instead of what you keep
> **Harness** FastIO required

---

## 1. The problem

`n` movies each run from `a` to `b`. You can watch a movie only in
full, and never two at once. Movies that touch at an endpoint are
fine — finishing one at time `5` lets you start another at time `5`.
Maximise the number of movies watched.

**Input.** Line 1: `n`. Then `n` lines, each with `a` and `b`.

**Output.** One integer — the maximum number of movies.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| times | `1 ≤ a < b ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
3
3 5
4 9
5 8

Output
2
```

Watch `(3,5)` then `(5,8)` — they touch at `5`, which is allowed.
`(4,9)` overlaps both, so three is impossible.

---

## 2. What is really being asked

**This is textbook interval scheduling**, the canonical example of a
greedy that is provably optimal. The whole problem is choosing the
right sort key, and there are three plausible ones — only one works.

**The right key is the end time, and the reason is "keep the machine
free".** After you commit to a movie, the only thing that matters
about it is when it releases you. Its start time, its length, its
title — all irrelevant going forward. So among movies you could watch
right now, take the one that frees you earliest; that leaves the
largest possible remaining window, and a larger window can never hold
fewer movies.

**The contrast with problem 05 is the point of this pair.** There you
*counted* overlaps and the answer was a sweep. Here you *choose* a
non-overlapping subset and the answer is a greedy. Same input shape,
completely different machinery.

---

## 3. Brute force

**The honest first idea, said out loud.** "Try every subset of movies;
keep the largest one that has no overlaps."

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 20      ⇒  2²⁰ · 20 ≈ 2·10⁷    (fine)
n = 40      ⇒  2⁴⁰ · 40 ≈ 4·10¹³   (~5 days)
n = 2·10⁵   ⇒  not a number worth writing down
```

An `O(n²)` DP — sort by end, `dp[i] = max(dp[i−1], 1 + dp[prev(i)])`
— is the polynomial fallback, and at `4·10¹⁰` operations it still
TLEs. The greedy is not a faster DP; it is a different argument that
removes the need for one.

**The two wrong greedies are the real content here.** Both are things
candidates say out loud, and both fail on three-movie inputs:

```
earliest START first
  movies (1,10) (2,3) (4,5)
  takes (1,10)             → 1      optimal (2,3)(4,5) → 2

shortest DURATION first
  movies (1,5) (4,6) (5,10)
  takes (4,6), blocks both  → 1      optimal (1,5)(5,10) → 2
```

**Read it as:** earliest-start can commit you to a movie that eats the
whole evening, and shortest-duration can commit you to a short movie
that straddles the only clean break in the schedule.

---

## 4. Optimal approach

Sort by end time. Sweep once, taking any movie that starts at or after
the last end time you committed to.

```
 time     1  2  3  4  5  6  7  8  9  10
 (3,5)          ├─────┤
 (5,8)                ├───────────┤
 (4,9)             ├──────────────────┤

 sorted by END:  (3,5)   (5,8)   (4,9)

 (3,5)   3 ≥ 0   take   lastEnd = 5   count = 1
 (5,8)   5 ≥ 5   take   lastEnd = 8   count = 2
 (4,9)   4 < 8   skip
```

**The exchange argument — say this in the interview.** Let `g` be the
movie with the smallest end time overall, and let `OPT` be any optimal
schedule.

1. If `OPT` already contains `g`, there is nothing to do.
2. Otherwise let `o` be the movie in `OPT` that finishes first. By
   the choice of `g`, `end(g) ≤ end(o)`. Swap `o` out and `g` in.
   Every other movie in `OPT` starts at or after `end(o)`, hence at or
   after `end(g)` — so nothing conflicts with `g`, and the schedule is
   still legal and still the same size.

Now delete `g` and every movie overlapping it, and repeat the argument
on what remains.

**Read it as:** the earliest-finishing movie can always be swapped
into an optimal schedule without breaking it or shrinking it, so
taking it first is never a mistake.

- `end(g) ≤ end(o)` is the load-bearing step, and it is true only
  because `g` was chosen by *end* time. Choose by start time or
  duration and the swap can conflict — which is exactly why the wrong
  greedies in §3 fail.

**The steps.** Pack each movie into one `long` as `end << 32 | start`
so a plain numeric sort orders by end (toolkit §4.2); shuffle and
sort; sweep with `lastEnd = 0`, taking a movie whenever
`start ≥ lastEnd` and setting `lastEnd = end`.

**Invariant.** After processing a prefix of the end-sorted list,
`count` is the maximum number of non-overlapping movies selectable
from that prefix, and `lastEnd` is the smallest end time achievable
by any such maximum selection.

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

        // pack as end<<32 | start: numeric order == order by end
        long[] mv = new long[n];
        for (int i = 0; i < n; i++) {
            int a = io.nextInt(), b = io.nextInt();
            mv[i] = (long) b << 32 | (a & 0xFFFFFFFFL);
        }
        shuffleSort(mv);

        int count = 0, lastEnd = 0;   // times >= 1, so 0 is safe
        for (int i = 0; i < n; i++) {
            int start = (int) mv[i];
            int end = (int) (mv[i] >> 32);
            if (start >= lastEnd) {   // touching endpoints allowed
                count++;
                lastEnd = end;
            }
        }

        io.println(count);
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(long[] x) {
        Random rnd = new Random();
        for (int p = x.length - 1; p > 0; p--) {
            int q = rnd.nextInt(p + 1);
            long t = x[p]; x[p] = x[q]; x[q] = t;
        }
        Arrays.sort(x);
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

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All subsets | `O(2ⁿ · n)` | `O(n)` | Hopeless past `n ≈ 25` |
| DP over end-sorted | `O(n²)` | `O(n)` | TLE (~400 s) |
| Sort by start / length | `O(n log n)` | `O(n)` | **Wrong answer** |
| Sort by end + sweep | `O(n log n)` | `O(n)` | **Accepted**, best |

---

## 7. Gotchas

- **`start >= lastEnd`, not `>`.** Touching endpoints are legal here —
  the sample's answer of `2` depends on it. Using `>` silently prints
  `1` on the sample, which is the fastest way to catch the bug.
- **Sort by end, never by start.** The commonest wrong submission on
  this problem, and §3 shows the three-movie input that exposes it.
- **`lastEnd = 0` is a valid sentinel** because `a ≥ 1`. Using
  `Integer.MIN_VALUE` also works; using `-1` with times that could be
  `0` would not.
- **Pack, do not allocate.** An `int[n][2]` or a `Comparator` over a
  `Movie[]` costs `2·10⁵` object headers and a boxed comparison per
  swap — toolkit traps 4 and 7. The `long` packing keeps the sort in
  primitives.
- **`(int) mv[i]` recovers the start** because starts are positive and
  below `2³¹`; the `& 0xFFFFFFFFL` going in stops sign extension from
  corrupting the end field.
- **Shuffle the `long[]` too.** `Arrays.sort(long[])` is the same
  dual-pivot quicksort with the same adversarial worst case.

---

## 8. Interview angle

- **What the interviewer probes.** The proof, not the code. Every
  candidate sorts by end time because they remember it; the senior
  answer states *why* — "the earliest-finishing interval can always be
  exchanged into an optimal solution" — and can produce the two
  counterexamples that kill the other sort keys on demand.
- **The follow-up they ask next.** "Return the movie list, not the
  count." Keep the index beside each packed value, or re-scan — easy,
  and they are checking your greedy was real.
- **The harder follow-up.** "Each movie has a value; maximise total
  value." The greedy dies instantly — a long, valuable movie can beat
  two short ones — and you switch to weighted interval scheduling:
  sort by end, binary search the last compatible interval, DP. That
  is the `O(n log n)` answer they want to hear.
- **Where the pattern transfers.** LC 435 (Non-overlapping Intervals)
  is the same greedy phrased as a removal count, LC 452 (Minimum
  Arrows to Burst Balloons) is the same greedy exactly, and LC 1353
  (Maximum Events) is the version where a heap replaces the sweep.
