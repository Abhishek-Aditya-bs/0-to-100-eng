# 05. Restaurant Customers

> **CSES 1619** · [Task page](https://cses.fi/problemset/task/1619)
> **Difficulty** ★★★☆☆ · **Pattern** Sweep line over +1/−1 events
> **LeetCode cousin** Meeting Rooms II (LC 253) — the same sweep,
> asking for the same peak under a different name
> **Harness** FastIO required

---

## 1. The problem

`n` customers each arrive at time `a` and leave at time `b`. Find the
largest number of customers present in the restaurant at the same
moment. All `2n` times are distinct, so nobody arrives exactly as
somebody else leaves.

**Input.** Line 1: `n`. Then `n` lines, each with `a` and `b`.

**Output.** One integer — the maximum simultaneous occupancy.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| times | `1 ≤ a < b ≤ 10⁹` |
| distinctness | all `2n` values differ |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
3
5 8
2 4
3 9

Output
2
```

Between times `3` and `4` the customers `(2,4)` and `(3,9)` overlap;
between `5` and `8` the customers `(5,8)` and `(3,9)` overlap. Never
all three — `(2,4)` is long gone by time `5`. The peak is `2`.

---

## 2. What is really being asked

**This is not a problem about intervals, it is a problem about a
counter.** You never need to know *which* customers overlap, only how
many. That distinction is the whole difficulty drop: comparing
intervals pairwise is quadratic, counting a running total is linear.

**The reframe.** Forget the intervals. Emit `2n` events — `+1` at
every arrival, `−1` at every departure — sort them by time, and walk
left to right adding them up. The running total *is* the occupancy at
that instant, and the answer is its maximum. That is a **sweep line**:
an imaginary vertical line moving along the time axis, with the
algorithm storing only what changes as it crosses each event.

**Why you cannot use a difference array.** The classic `O(range)`
trick — `diff[a]++`, `diff[b]--`, then prefix-sum — needs an array of
size `max(b)`. Here `b` reaches `10⁹`, which is 4 GB of `int`. The
range is the enemy; sorting the `2n` events instead makes the cost
depend on `n`, not on the coordinate range.

**You do not even need an event array.** Sorting arrivals and
departures separately gives two sorted streams, and merging them *is*
the sorted event list — two `int[]` and two pointers, no objects.

---

## 3. Brute force

**The honest first idea, said out loud.** "For each customer, count
how many other intervals overlap theirs, and take the maximum." Two
intervals `(a₁,b₁)` and `(a₂,b₂)` overlap exactly when
`a₁ < b₂ and a₂ < b₁`, so it is a clean nested loop.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ comparisons
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**And it needs care to even be correct.** The peak is attained at some
*arrival instant*, so you must count intervals covering `aᵢ` — not
intervals merely overlapping `(aᵢ, bᵢ)`, which overcounts. The sweep
sidesteps that subtlety by only ever asking about instants.

---

## 4. Optimal approach

```
 time    2  3  4  5  6  7  8  9
 (2,4)   ├──┤
 (3,9)      ├─────────────────┤
 (5,8)            ├─────────┤

 events  +1 +1 -1 +1       -1 -1
 running  1  2  1  2  2  2  1  0
             ▲     ▲
             └─────┴──── peak = 2
```

**The merge, without ever building an event array.** Sort the
arrivals into `a[]` and the departures into `b[]`, each ascending.
Then repeatedly take whichever of `a[i]`, `b[j]` is smaller — that is
the next event in time order.

```
 a = 2  3  5        b = 4  8  9        cur = 0, best = 0

 a[0]=2 < b[0]=4   arrive   cur=1  best=1   i=1
 a[1]=3 < b[0]=4   arrive   cur=2  best=2   i=2
 a[2]=5 > b[0]=4   depart   cur=1          j=1
 a[2]=5 < b[1]=8   arrive   cur=2  best=2   i=3   (i = n, stop)
```

**The steps.**

1. Read the `n` pairs into two `int[]` of length `n`.
2. Shuffle-then-sort both ascending (toolkit trap 4).
3. `i = j = cur = best = 0`. While `i < n`: if `a[i] < b[j]` then
   `cur++`, update `best`, `i++`; else `cur--`, `j++`.
4. Print `best`.

**Invariant.** At every step `cur = i − j`, the number of customers
who have arrived but not yet left — so `best` is the maximum
occupancy over every instant the sweep has crossed.

**Why the loop stops at `i < n` and `j` never runs off the end.**
After sorting, `a[i] < b[i]` holds for every `i`: the `i+1` smallest
departures belong to `i+1` customers, each of whom arrived before
their own departure, so at least `i+1` arrivals are below `b[i]`.
Hence whenever `i == j` the arrival branch is taken, `cur` never goes
negative, and `j < i ≤ n` at every decrement.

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

        int[] a = new int[n];      // arrivals
        int[] b = new int[n];      // departures
        for (int k = 0; k < n; k++) {
            a[k] = io.nextInt();
            b[k] = io.nextInt();
        }
        shuffleSort(a);
        shuffleSort(b);

        int i = 0, j = 0, cur = 0, best = 0;
        while (i < n) {
            if (a[i] < b[j]) {     // next event is an arrival
                cur++;
                if (cur > best) best = cur;
                i++;
            } else {               // next event is a departure
                cur--;
                j++;
            }
        }

        io.println(best);
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(int[] x) {
        Random rnd = new Random();
        for (int p = x.length - 1; p > 0; p--) {
            int q = rnd.nextInt(p + 1);
            int t = x[p]; x[p] = x[q]; x[q] = t;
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
| Pairwise overlap | `O(n²)` | `O(n)` | TLE (~400 s) |
| Difference array | `O(max b)` | `O(max b)` | MLE — 4 GB |
| Sort events as `long[]` | `O(n log n)` | `O(n)` | Accepted |
| Merge two sorted `int[]` | `O(n log n)` | `O(n)` | **Accepted** |

---

## 7. Gotchas

- **Ties are the trap this problem hides from you.** CSES guarantees
  all `2n` times are distinct, so `a[i] < b[j]` needs no tie rule.
  In the general version (LC 253, and every real calendar) a departure
  at time `t` must be processed *before* an arrival at time `t`, or a
  back-to-back booking counts as an overlap. Write `<=` on the
  departure side there, and say so in the interview.
- **Sort the two arrays independently.** Pairing them up is the
  mistake: an arrival and its own departure never need to stay
  together, because the counter does not care whose they are.
- **No difference array.** Times reach `10⁹`; only coordinate
  compression makes that idea viable, and by then the sweep is
  simpler.
- **`cur` and `best` fit `int`.** They are bounded by `n = 2·10⁵`.
  Toolkit trap 3 does not bite here.
- **Do not read the pairs into an `int[n][2]`.** That is `n` object
  headers; two flat `int[]` are one allocation each and stay in cache.

---

## 8. Interview angle

- **What the interviewer probes.** Whether "maximum overlap" triggers
  the word *sweep*. The one-sentence version — "turn each interval
  into a `+1` and a `−1`, sort by time, prefix-sum, take the max" —
  is the answer they are waiting for; everything after it is
  implementation.
- **The follow-up they ask next.** "Which interval was busiest?" or
  "return the time of the peak." Both are free: record the time at
  the moment `best` improves. That is deliberately easy — they are
  checking that your sweep really is a sweep and not a memorised
  formula.
- **The harder follow-up.** "Support inserting and deleting intervals
  online." The sweep dies — it needs all events up front — and you
  move to a segment tree with lazy range-add and a max query, the
  LC 732 (My Calendar III) structure.
- **Where the pattern transfers.** LC 253 (Meeting Rooms II), LC 1854
  (Maximum Population Year), LC 218 (The Skyline Problem) and LC 56
  (Merge Intervals) are all the same `+1/−1` sweep with a different
  quantity read off the running total.
