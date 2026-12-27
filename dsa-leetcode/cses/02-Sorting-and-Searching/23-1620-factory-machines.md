# 23. Factory Machines

> **CSES 1620** · [Task page](https://cses.fi/problemset/task/1620)
> **Difficulty** ★★★☆☆ · **Pattern** Binary search on the answer
> **LeetCode cousin** Minimum Time to Complete Trips — LC 2187
> **Harness** FastIO required

## 1. The problem

A factory has `n` machines running in parallel. Machine `i` needs `kᵢ`
seconds to make one product, and starts the next one immediately. You
need `t` products in total. Report the minimum number of seconds until
the `t`-th product is finished.

**Input.** First line: `n` and `t`. Second line: `n` integers `kᵢ`.

**Output.** One integer: the minimum time in seconds.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `t` | `1 ≤ t ≤ 10⁹` |
| `kᵢ` | `1 ≤ kᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3 7
3 2 5

Output:
8
```

In 8 seconds machine 1 makes `⌊8/3⌋ = 2`, machine 2 makes `⌊8/2⌋ = 4`,
machine 3 makes `⌊8/5⌋ = 1` — seven products. In 7 seconds they make
only `2 + 3 + 1 = 6`, so 8 is the first time that suffices.

## 2. What is really being asked

**Flip the unknown.** The instinct is to search over *schedules* —
which machine makes which product, in what order. That space is
astronomically large and it is the wrong object. Search over the
**answer** instead: guess a deadline `T` and ask a much easier
question, "is `T` enough?"

**Given `T`, the count is a closed form.** Machine `i` running flat out
for `T` seconds finishes `⌊T/kᵢ⌋` products — no scheduling decisions,
no interaction between machines. So

```
f(T)  =  Σ over i of  ⌊ T / kᵢ ⌋
```

**Read it as:** the total output by time `T` is the sum over machines
of how many whole `kᵢ`-second slots fit inside `T`.

- `Σ` (sigma) — sum over all `n` machines
- `⌊x⌋` — floor, i.e. integer division discarding the remainder

**`f` is non-decreasing, and that is the whole licence to binary
search.** More time never means fewer products, so the predicate
`f(T) ≥ t` is `false, false, …, false, true, true, …`. Finding the
first `true` on a monotone boolean array is binary search, and nothing
else about the problem matters.

## 3. Brute force

**The honest first idea.** Simulate. Keep a min-heap of "when does each
machine finish its current product", pop the earliest `t` times, and
report the last popped time.

**Cost.** Time `O(n + t log n)`, space `O(n)`.

```
t = 10⁹ pops, each ~log(2·10⁵) ≈ 18 heap steps  ⇒  1.8·10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~180 s  ⇒  TLE (limit 1.00 s)
```

Worse, a `PriorityQueue<Long>` boxes every one of those `10⁹` pops
(toolkit trap 7), pushing the real figure into the thousands of
seconds.

**The other honest idea, also dead.** Walk `T = 1, 2, 3, …` and
evaluate `f(T)` until it reaches `t`. That is `O(answer · n)`, and the
answer itself can be `10¹⁸` — worse than the simulation by nine orders
of magnitude.

Both failures share one cause: they enumerate the answer. Binary search
does not.

## 4. Optimal approach

Walk `f(T)` for the sample by hand. Each row is one machine's running
count; the bottom row is the sum.

```
 T    :  1  2  3  4  5  6  7  8  9
 ──────────────────────────────────
 k = 3:  0  0  1  1  1  2  2  2  3
 k = 2:  0  1  1  2  2  3  3  4  4
 k = 5:  0  0  0  0  1  1  1  1  1
 ──────────────────────────────────
 f(T)  :  0  1  2  3  4  6  6  7  8
 f ≥ 7 :  n  n  n  n  n  n  n  Y  Y
                                ▲ first true = 8
```

**Read it as:** each row is a staircase that only ever steps up, so the
sum is a staircase too. The `n…nY…Y` bottom row is exactly the shape
binary search needs.

**The bounds.** `lo = 1` always works. For `hi`, take the fastest
machine alone: if `kₘᵢₙ = min kᵢ`, then in `kₘᵢₙ · t` seconds that one
machine already makes `t` products, so the true answer is never larger.

```
hi  =  kₘᵢₙ · t   ≤   10⁹ · 10⁹   =   10¹⁸
long max         =   9.22·10¹⁸        (fits, with room)
```

**Read it as:** the search range spans `10¹⁸`, so every bound, every
midpoint, and every product in the check must be a `long` — and `int`
would overflow before the first iteration.

**The steps.**

1. Read `n`, `t`, and the `kᵢ`; track `kₘᵢₙ` on the way in.
2. Set `lo = 1`, `hi = kₘᵢₙ · t` as a `long` product.
3. While `lo < hi`: let `mid = lo + (hi − lo)/2`. If `f(mid) ≥ t`, set
   `hi = mid`, else `lo = mid + 1`.
4. Print `lo`.

**Invariant.** The answer always lies in `[lo, hi]`: `f(hi) ≥ t` holds
at every step, and `f(lo − 1) < t`. When `lo = hi` the interval holds
exactly one value, and it is the first `T` with `f(T) ≥ t`.

**The check must stop early.** `f(T)` as a true sum can reach
`n · T = 2·10⁵ · 10¹⁸ = 2·10²³`, which overflows `long` badly enough to
go negative and make the predicate lie. Return `true` the moment the
running total reaches `t`:

```
made < t ≤ 10⁹   before each addition
T / kᵢ  ≤ 10¹⁸
made after       < 10⁹ + 10¹⁸  <  9.22·10¹⁸   ⇒ never overflows
```

**Read it as:** because you bail out as soon as the total is big
enough, the accumulator is never more than one term past `t`, and one
term is at most `10¹⁸`. The early return is a correctness fix, not an
optimisation.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static long t;
    static int[] k;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        t = io.nextInt();
        k = new int[n];
        int minK = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            k[i] = io.nextInt();
            if (k[i] < minK) minK = k[i];
        }

        // the fastest machine alone needs minK * t seconds
        long lo = 1, hi = (long) minK * t;
        while (lo < hi) {
            long mid = lo + (hi - lo) / 2;
            if (enough(mid)) hi = mid;
            else lo = mid + 1;
        }
        io.println(lo);
        io.flush();
    }

    // can the machines finish t products within T seconds?
    static boolean enough(long T) {
        long made = 0;
        for (int i = 0; i < n; i++) {
            made += T / k[i];
            if (made >= t) return true;   // bail out: anti-overflow
        }
        return false;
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

## 6. Complexity

| Approach | Time | Space | Verdict at max input |
|---|---|---|---|
| Min-heap, pop t times | `O(t log n)` | `O(n)` | ~180 s, TLE |
| Scan T upward | `O(answer · n)` | `O(n)` | hopeless (`10²³`) |
| Binary search on T | `O(n log(kt))` | `O(n)` | 60 × 2·10⁵, ~0.1 s |

## 7. Gotchas

- **`int hi = minK * t` overflows silently.** `10⁹ · 10⁹` wraps to
  garbage and the search collapses. Write `(long) minK * t` — the cast
  must be on an *operand*, not on the result.
- **No early return in `enough` is a wrong answer, not a slow one.**
  The unbounded sum reaches `10²³`, wraps negative, `made >= t` turns
  false, and the search converges to `hi` — a plausible-looking but
  wrong number. This is the bug that costs people the problem.
- **`hi = t · max kᵢ` is a legal but bad bound.** It is correct yet up
  to `n` times larger than needed; worse, people write `t · kᵢ` for an
  arbitrary `i`, which is *not* an upper bound and can under-shoot.
- **Use the `hi = mid` / `lo = mid + 1` template, not `hi = mid − 1`.**
  This is the "leftmost true" form: it terminates because `mid < hi`
  whenever `lo < hi`, so `hi` strictly decreases.
- **`n = 1` and `t = 1` must work.** Then `hi = k₀` and the loop
  returns `k₀` immediately — worth checking, because an off-by-one in
  `lo = 0` would return `0` here.

## 8. Interview angle

- **What is probed:** recognising that the search space is the answer,
  not the schedule. The tell is any question of the form "minimum time
  / maximum capacity / smallest divisor such that …" with a cheap
  feasibility check. State the predicate and prove it is monotone —
  that proof *is* the interview answer.
- **The follow-up they always ask:** "why is your `hi` valid?" Have the
  one-line argument ready — the fastest machine alone finishes in
  `kₘᵢₙ · t`. A binary search with an unjustified upper bound is a red
  flag even when it passes the tests.
- **The second follow-up:** "now machines have a startup cost `cᵢ`, so
  machine `i` makes `⌊(T − cᵢ)/kᵢ⌋` when `T ≥ cᵢ`." The predicate is
  still monotone, so the same skeleton works unchanged — which is the
  point of separating the search from the check.
- **Transfers to:** LC 2187 (identical), LC 1011 Capacity To Ship
  Packages, LC 875 Koko Eating Bananas, LC 1482 Bouquets, LC 410 Split
  Array Largest Sum. All are the same skeleton with a different `f`.
