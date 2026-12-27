# 07. Food Division

> **CSES 1189** · [Task page](https://cses.fi/problemset/task/1189)
> **Difficulty** ★★★★☆ · **Pattern** Ring flow, prefix sums, median
> **LeetCode cousin** Minimum Moves to Equal Array Elements II (462)
> **Harness** FastIO required

---

## 1. The problem

`n` children sit around a **round** table. Child `i` currently holds
`aᵢ` units of food and wants exactly `bᵢ`. The totals already match
(`Σaᵢ = Σbᵢ`). One step moves **one unit** from a child to one of the
two neighbours. Print the minimum number of steps.

**Input** — line 1: `n`. Line 2: `a₁ … aₙ`. Line 3: `b₁ … bₙ`.

**Output** — one integer: the minimum number of steps.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ`, `bᵢ` | `0 ≤ aᵢ, bᵢ ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input             Output
3                 2
3 5 0
2 4 2
```

Child 1 hands one unit to child 3 (they are neighbours — the table is
round), and child 2 hands one unit to child 3. Two moves, and the
holdings become `2 4 2`.

---

## 2. What is really being asked

**Classification first.** This is not a simulation and not a DP. It is
a **minimum-cost flow on a cycle**, and a cycle is simple enough that
the flow collapses to one free variable. Once you see that, the whole
problem is "minimise `Σ|Pᵢ + t|` over `t`", which is the **median**
lemma from LeetCode 462 wearing a tablecloth.

**Stop tracking children, start tracking edges.** A step is a unit
crossing one of the `n` edges of the ring. If `cᵢ` is the **net** number
of units that cross edge `i → i+1` in the clockwise direction (negative
means net counter-clockwise), then the total number of steps is at
least `Σ|cᵢ|` — every step changes exactly one `cᵢ` by one.

**The balance equation kills all but one degree of freedom.** Write
`dᵢ = aᵢ − bᵢ` for child `i`'s surplus. Child `i` receives `c_{i−1}`,
sends `cᵢ`, so `aᵢ + c_{i−1} − cᵢ = bᵢ`, i.e. `cᵢ = c_{i−1} + dᵢ`. Fix
the single unknown `t = cₙ` (the flow across the wrap-around edge) and
every other edge follows:

```
c_i = t + P_i        where  P_i = d_1 + d_2 + ... + d_i
```

**Read it as:** the flow on edge `i` is the running surplus of children
`1…i`, shifted by one global constant `t`.

- `Pᵢ` — prefix sum of the surpluses, `P₀ = 0`
- `t` — how much food we decide to push across the seam between child
  `n` and child `1`; every choice of `t` is a legal flow
- `Pₙ = 0` because the totals match, so `cₙ = t` is consistent

**So the answer is `min over t of Σᵢ |Pᵢ + t|`** — one-dimensional, and
the minimiser of a sum of absolute deviations is the median.

---

## 3. Brute force

**The honest first idea.** "The optimum `t` must be one of the values
`−Pᵢ`, because the objective is piecewise linear with breakpoints
there." That is true, so: try all `n` candidates, and for each one sweep
the array to add up `Σ|Pᵢ + t|`.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ absolute values
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The tempting wrong fix** is worse than slow — it is incorrect. Many
people skip `t` entirely and simulate "carry the surplus clockwise",
which is exactly `t = 0`. On `a = 0 0 3`, `b = 1 1 1` that pays
`|−1| + |−2| + 0 = 3`, while pushing across the seam (`t = 1`) pays
`0 + 1 + 1 = 2`. On a **line** (CSES *Stick Lengths* style) `t = 0` is
forced and the greedy is right; on a **ring** it is not.

---

## 4. Optimal approach

Take the sample: `a = 3 5 0`, `b = 2 4 2`, so `d = +1 +1 −2` and the
prefix sums are `P = 1, 2, 0`.

```
            child 1  (d=+1)
              ╱   ╲
     c_3 = t ╱     ╲ c_1 = t + 1
            ╱       ╲
   child 3 ●─────────● child 2
    (d=-2)  c_2 = t+2  (d=+1)

   cost(t) = |t+1| + |t+2| + |t+0|
   t =  0 → 1 + 2 + 0 = 3
   t = -1 → 0 + 1 + 1 = 2      ← best, and -1 = -median(1,2,0)
   t = -2 → 1 + 0 + 2 = 3
```

**Read it as:** shifting `t` slides every edge flow by the same amount;
the cost is the total distance from the point `−t` to the `n` points
`Pᵢ` on a number line, so put `−t` at their median.

Numbered:

1. Read `a` and `b`, form `dᵢ = aᵢ − bᵢ` **as a `long` running sum**.
2. Store the `n` prefix sums `P₁ … Pₙ` (note `Pₙ = 0` always).
3. Sort them and take `M = P[n/2]`, the median.
4. Answer `= Σᵢ |Pᵢ − M|`.

**Invariant.** For every `t`, the assignment `cᵢ = t + Pᵢ` is a feasible
set of edge flows, and every feasible set of edge flows has this form —
so the search over all schedules is exactly the search over one integer.

**Why the lower bound `Σ|cᵢ|` is achieved.** Each step moves one unit
across one edge, so no schedule beats `Σ|cᵢ|`. It is reachable: if a
child that still owes a unit is empty, the child upstream of it still
owes it a unit, and walking that chain around the ring must reach
someone holding food — if nobody held food the table would be empty and
every remaining requirement would already be zero.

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
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        // pre[i] = d_1 + ... + d_(i+1),  d_i = a_i - b_i
        long[] pre = new long[n];
        long run = 0;
        for (int i = 0; i < n; i++) {
            run += a[i] - io.nextInt();   // b_i read in place
            pre[i] = run;
        }

        shuffle(pre);                     // trap 4: no quicksort hack
        Arrays.sort(pre);
        long med = pre[n / 2];            // either middle is fine

        long ans = 0;
        for (int i = 0; i < n; i++) ans += Math.abs(pre[i] - med);
        io.println(ans);
        io.flush();
    }

    static void shuffle(long[] x) {
        Random rnd = new Random();
        for (int i = x.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = x[i]; x[i] = x[j]; x[j] = t;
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
| Try every breakpoint `t` | `O(n²)` | `O(n)` | 4·10¹⁰ ops — TLE |
| Greedy `t = 0` carry | `O(n)` | `O(1)` | fast but **wrong** |
| Prefix sums + median | `O(n log n)` | `O(n)` | ~2·10⁵ log — AC |

The `log n` is only the sort; quickselect would make it `O(n)`, but at
`n = 2·10⁵` the sort costs under 20 ms and is not worth the risk.

---

## 7. Gotchas

- **Overflow is the headline trap.** `|dᵢ| ≤ 10⁶` and `n = 2·10⁵`, so a
  prefix sum reaches `2·10¹¹` and the final answer reaches
  `n · max|Pᵢ| = 4·10¹⁶`. `int` dies twice over — `long` everywhere.
- **The prefix array must be the `n` sums `P₁ … Pₙ`, not `P₀ … P_{n−1}`
  and not `n+1` of them.** Including `P₀ = 0` as an extra element adds
  a phantom point and shifts the median. `Pₙ = 0` is already in the
  list and belongs there: it is the seam edge.
- **`n` even is not a special case.** Any point between the two middle
  values minimises the sum of distances; `pre[n/2]` is one of them.
- **Do not sort `a` or `b`** — only the prefix sums get sorted.
- `n = 1` is legal: `d₁ = 0`, `P = {0}`, answer `0`. The code handles it
  without a branch.
- Trap 4 from [00 — Java Toolkit](../00-Java-Toolkit.md): shuffle before
  `Arrays.sort(long[])`, or accept a dual-pivot quicksort worst case.

---

## 8. Interview angle

- **The probe is "why is one variable enough?"** Anyone can say
  "median". The signal is deriving `cᵢ = c_{i−1} + dᵢ` from the balance
  equation and noticing that a cycle has exactly one independent flow.
  Say the words "the cycle space of a ring is one-dimensional".
- **The expected follow-up is the line version** (no wrap-around edge).
  Then `t` is forced to `0` and the answer is `Σ|Pᵢ|` in `O(n)` with no
  sort — that is LeetCode *Candy / Gas Station* territory.
- **The harder follow-up: a tree instead of a ring.** Every edge's flow
  becomes forced (subtree surplus), there is no free variable at all,
  and the answer is `Σ over edges |subtree surplus|` by one DFS.
- **Transfers to LeetCode 462.** Same median lemma, and prove it in one
  line: moving `x` right past `k` of the points and away from the other
  `n − k` changes the cost by `k − (n − k)`, zero at the median.
