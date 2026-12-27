# 23. Minimum Cost Pairs

> **CSES 3402** · [Task page](https://cses.fi/problemset/task/3402)
> **Difficulty** ★★★★★ · **Pattern** Sorted gaps + regret-heap greedy
> **LeetCode cousin** none — closest instinct is Furthest Building You Can Reach (1642)
> **Harness** FastIO required — `2·10⁵` in, `10⁵` out

---

## 1. The problem

You are given `n` integers. Pairing two of them costs the absolute
difference of their values, and every element may be used in at most one
pair. For **every** `k` from `1` to `⌊n/2⌋`, print the minimum total cost
of forming exactly `k` pairs.

**Input** — line 1: `n`. Line 2: `n` integers `x_1 … x_n`.

**Output** — `⌊n/2⌋` integers: the minimum cost for `k = 1, 2, …, ⌊n/2⌋`.

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 2·10⁵` |
| `x_i` | `1 ≤ x_i ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                  Output
8                      0 0 1 6
3 1 2 7 9 3 4 7
```

Sorted, the array is `1 2 3 3 4 7 7 9`. One pair: `(3,3)`, cost `0`.
Two: `(3,3)` and `(7,7)`, cost `0`. Three: add `(1,2)`, cost `1`. Four:
`(1,2) (3,3) (4,7) (7,9)`, cost `0 + 0 + 3 + 2 = 6` — with four pairs
every element is used, so the expensive `(4,7)` gap is unavoidable.

---

## 2. What is really being asked

**This is a hard problem and its solve count says so.** Three separate
ideas stack up, and skipping any one of them leaves you with something
that is either wrong or `O(n²)`. Take them in order.

**Idea 1 — sort, and only adjacent elements ever pair.** Suppose an
optimal solution pairs `a_i` with `a_j`, `j > i+1`, in the sorted array.
Two pairs never cross or nest (uncross them and the total cost does not
increase), so `a_{i+1}` is unpaired. Swap the partner: `(a_i, a_{i+1})`
costs `a_{i+1} − a_i ≤ a_j − a_i`. Repeat until every pair is a
neighbouring couple.

**Idea 2 — the problem is now about gaps, not values.** Let
`d_t = a_{t+1} − a_t` for `t = 1 … n−1`. Choosing a pair means choosing
one gap. Two chosen gaps may not share an element, which means their
indices may not be adjacent. So:

> **Choose `k` of the `n−1` gaps, no two adjacent, minimising the sum.**

Every trace of the original story is gone.

**Idea 3 — all `k` at once, incrementally.** The `k = 3` answer is not
the `k = 2` answer plus one more gap: the optimum can reshuffle
completely. But the sequence of optima is **convex**, and a greedy that
can *undo* its earlier choices walks along it one step at a time. That
undo is the "regret" trick of section 4 and it is the whole solution.

**Named parent technique:** exchange-argument greedy with a lazy
min-heap over a doubly linked list — the same machine used for
"maximum sum of `k` non-adjacent elements".

---

## 3. Brute force

**The honest first idea, after the sort.** A DP over gaps. Let
`dp[t][j]` be the cheapest way to choose `j` non-adjacent gaps among the
first `t`:

```java
// dp[t][j] = min cost, j gaps chosen among gaps 1..t
dp[t][j] = Math.min(dp[t - 1][j],            // skip gap t
                    dp[t - 2][j - 1] + d[t]); // take gap t
```

**Cost.** Time `O(n · ⌊n/2⌋)`, space `O(n)` with a rolling row.

```
n = 2·10⁵  ⇒  states = (n−1) · n/2 ≈ 2·10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the DP is correct, short, and exactly what you should
write if `n ≤ 5000`. It fails only because the problem demands every `k`
at full size.

**The clever-looking repair also fails.** The cost curve is convex in
`k`, so the Aliens/Lagrangian trick applies: penalise each pair by `λ`,
solve the unconstrained problem in `O(n)`, binary-search `λ` to hit `k`
pairs. That is `O(n log C)` **per `k`**, and there are `10⁵` values of
`k` — `2·10¹¹` operations, worse than the DP. Convexity is the right
observation; binary-searching it once per `k` is the wrong use of it.

---

## 4. Optimal approach

The picture after sorting — this is the real input to the algorithm:

```
 sorted   1    2    3    3    4    7    7    9
 gaps       1    1    0    1    3    0    2
 index      1    2    3    4    5    6    7

 pick k of the gaps, never two side by side
   k = 1 →  {3}              cost 0
   k = 2 →  {3, 6}           cost 0
   k = 3 →  {1, 3, 6}        cost 1
   k = 4 →  {1, 3, 5, 7}     cost 6   ← forced, only one such set
```

**The regret step.** Take the cheapest live gap `i`. That may be wrong
later — but there is only **one** way it can be wrong: a better solution
would have skipped `i` and taken *both* its neighbours `L` and `R`
instead (taking just one of them is never better, because `i` was the
minimum). So price that repair and keep it on the shelf:

```
 before :  … ── L ── i ── R ── …        take i, pay val[i]

 repair cost = val[L] + val[R] − val[i]     ≥ 0

 after  :  … ─────── z ─────── …        one node, priced at the
                                         repair, neighbours deleted
```

**Read it as:** replacing `L, i, R` by a single node `z` whose value is
the repair cost makes "undo `i`, take `L` and `R`" available as an
ordinary future pick — choosing `z` later costs exactly the difference,
and it still adds one to the pair count (two taken, one given back).

- `val[z] = val[L] + val[R] − val[i] ≥ 0` because `val[i]` was the
  global minimum, so the packed heap key never goes negative.
- If `i` sits at either end of the list there is no repair to offer:
  delete `i` and its single neighbour and insert nothing.

**The steps.**

1. Sort `a` (shuffle first — toolkit trap 4). Build `d[1 … n−1]`.
2. Put every gap in a min-heap as a packed `long`, and in a doubly
   linked list so each node knows its neighbours.
3. Repeat `⌊n/2⌋` times: pop until a live node `i` appears, add `val[i]`
   to the running total, print it as answer `k`, then perform the
   regret step above, marking `i`, `L`, `R` dead and pushing `z`.

**Why the heap never runs dry.** Each round shortens the live list by at
most `2` (three out, one in), and the list starts with `n−1` nodes, so
after `⌊n/2⌋ − 1` rounds at least one node survives. That also matches
the combinatorial fact that `⌈(n−1)/2⌉ = ⌊n/2⌋` gaps is exactly the
maximum number of non-adjacent gaps available.

**Invariant.** After round `k`, the running total is the true optimum
for `k` pairs, and the live list is an instance of the same problem
whose own optimum extends it.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static long[] heap;
    static int hn = 0;

    static void push(long v) {              // packed (value,id)
        int i = hn++;
        heap[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (heap[p] <= heap[i]) break;
            long t = heap[p]; heap[p] = heap[i]; heap[i] = t;
            i = p;
        }
    }

    static long pop() {
        long top = heap[0];
        heap[0] = heap[--hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, m = i;
            if (l < hn && heap[l] < heap[m]) m = l;
            if (r < hn && heap[r] < heap[m]) m = r;
            if (m == i) break;
            long t = heap[m]; heap[m] = heap[i]; heap[i] = t;
            i = m;
        }
        return top;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        shuffle(a);
        Arrays.sort(a);

        int m = n - 1;                      // number of gaps
        int cap = m + n / 2 + 2;            // room for merged nodes
        long[] val = new long[cap];
        int[] pv = new int[cap], nx = new int[cap];
        boolean[] live = new boolean[cap];
        heap = new long[cap + 5];

        for (int i = 0; i < m; i++) {
            val[i] = a[i + 1] - a[i];
            pv[i] = i - 1;
            nx[i] = i + 1 < m ? i + 1 : -1;
            live[i] = true;
            push(val[i] << 20 | i);
        }

        int fresh = m;
        long ans = 0;
        StringBuilder sb = new StringBuilder();
        for (int k = 1; k <= n / 2; k++) {
            int i;
            do {
                i = (int) (pop() & 0xFFFFF);
            } while (!live[i]);             // lazy deletion

            ans += val[i];
            if (k > 1) sb.append(' ');
            sb.append(ans);

            int L = pv[i], R = nx[i];
            live[i] = false;
            int lo = i, hi = i;
            if (L != -1) { live[L] = false; lo = L; }
            if (R != -1) { live[R] = false; hi = R; }
            int outL = pv[lo], outR = nx[hi];

            if (L != -1 && R != -1) {       // offer the repair
                int z = fresh++;
                val[z] = val[L] + val[R] - val[i];
                live[z] = true;
                pv[z] = outL; nx[z] = outR;
                if (outL != -1) nx[outL] = z;
                if (outR != -1) pv[outR] = z;
                push(val[z] << 20 | z);
            } else {                        // border: no repair
                if (outL != -1) nx[outL] = outR;
                if (outR != -1) pv[outR] = outL;
            }
        }
        io.println(sb);
        io.flush();
    }

    // toolkit trap 4: kill quicksort's adversarial case
    static void shuffle(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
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

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Enumerate pairings | super-exponential | — | impossible |
| Gap DP `dp[t][j]` | `O(n²)` | `O(n)` | `2·10¹⁰`, ~200 s, TLE |
| Aliens trick, once per `k` | `O(n² log C)` | `O(n)` | worse than the DP |
| Regret heap | `O(n log n)` | `O(n)` | `~4·10⁶`, ~0.25 s, AC |

---

## 7. Gotchas

- **Allocate a fresh id for the merged node.** Reusing index `i` makes
  stale heap entries indistinguishable from the new one when the values
  happen to coincide, and the greedy then spends one pick twice. A new
  id plus a `live[]` flag makes lazy deletion airtight.
- **Border nodes get no repair node.** When the chosen gap is first or
  last in the live list, delete it and its single neighbour and push
  nothing. Inserting `val[L] + val[R] − val[i]` with a missing
  neighbour treated as `0` invents a cheaper-than-possible move and
  silently produces answers that are too small.
- **`cap = (n−1) + n/2 + 2`.** Merged nodes are extra ids; sizing the
  arrays at `n` overflows on the first border-free input.
- **Pack, do not box.** `PriorityQueue<int[]>` at `3·10⁵` entries is
  toolkit trap 7; `value << 20 | id` in a `long[]` heap keeps the whole
  loop primitive. `20` bits covers `cap ≤ 3·10⁵ < 2²⁰`.
- **`long` for the running total**, even though the true answer is
  bounded by `max − min ≤ 10⁹`: the intermediate `val[L] + val[R]` can
  reach `2·10⁹` and overflow an `int` before the subtraction lands.
- **Shuffle before `Arrays.sort(int[])`.** Toolkit trap 4 — `10⁵`
  elements of an anti-quicksort pattern is a real risk here because the
  values come straight from the input.

---

## 8. Interview angle

- **The probe.** The interviewer wants to hear the modelling collapse:
  *"sort, look at adjacent gaps, and it becomes pick `k` non-adjacent
  numbers with minimum sum."* Everything after that is a known
  technique; getting there is the part being scored.
- **The follow-up.** "Why does greedy-with-undo give the optimum for
  every `k`, not just a locally good answer?" Answer with convexity: the
  marginal cost of the `k`-th pair is non-decreasing, each round buys the
  cheapest available marginal, and the repair node prices the only
  exchange that could ever beat it.
- **The variant they will try.** "Now every element *must* be paired."
  That is the single `k = ⌊n/2⌋` answer, which the same run already
  prints last — a good moment to point out that the incremental
  algorithm answered a whole family of questions for the price of one.
- **Transfers to.** Furthest Building You Can Reach (1642) and IPO (502)
  use the same "commit now, keep a heap of regrets" shape; the linked
  list + lazy heap combination is also the standard tool for
  slope-trick-adjacent problems.
