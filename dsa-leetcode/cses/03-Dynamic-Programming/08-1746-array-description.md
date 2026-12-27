# 08. Array Description

> **CSES 1746** · [Task page](https://cses.fi/problemset/task/1746)
> **Difficulty** ★★★☆☆ · **Pattern** Positional DP over value states
> **LeetCode cousin** Knight Dialer (LC 935) — count length-`n` walks
> in a small state graph, same `dp[step][state]` shape
> **Harness** BufferedReader is fine

---

## 1. The problem

You are told an array has `n` elements, each between `1` and `m`, and
that **neighbouring elements differ by at most 1**. Some elements are
given; the rest are written as `0`, meaning unknown. Count the arrays
consistent with this description, modulo `10⁹ + 7`.

**Input.** Line 1: `n` and `m`. Line 2: the `n` values `x₁ … xₙ`,
where `0` marks an unknown.

**Output.** One integer: the number of valid arrays, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (length) | `1 ≤ n ≤ 10⁵` |
| `m` (value range) | `1 ≤ m ≤ 100` |
| `xᵢ` | `0 ≤ xᵢ ≤ m` (`0` = unknown) |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
3 5
2 0 2

Output
3
```

The middle slot must be within 1 of both neighbours, which are both 2,
so it is 1, 2 or 3: the arrays are `[2,1,2]`, `[2,2,2]`, `[2,3,2]`.

---

## 2. What is really being asked

**Count the walks of length `n` in a path graph, with some stops
pinned.** Make a node for each value `1 … m` and connect `v` to
`v-1`, `v` and `v+1`. An array satisfying the description is exactly a
walk that visits `n` nodes in sequence. A known `xᵢ` pins step `i` to
one node; a `0` leaves it free.

**The state is the value, not the array.** That is the whole
compression. Two partial arrays that agree on their last element are
interchangeable from then on, because the only constraint reaching
forward is `|aᵢ - aᵢ₊₁| ≤ 1`. So the state is `(position, last value)`
— `10⁵ × 100 = 10⁷` states, each cheap.

**Same skeleton as every "count strings with local rules" problem.**
Knight Dialer, attendance records, tiling recurrences: `dp[i][state]`
summed over the states that may precede `state`. The only per-problem
work is naming the adjacency and the per-step bans.

---

## 3. Brute force

**The honest first idea.** Fill each unknown slot with every value in
`1 … m`, then check the whole array. If `k` slots are unknown, that is
`mᵏ` candidates, each verified in `O(n)`.

**Cost.** Time `O(mᵏ · n)`, space `O(n)`.

```
n = 3,   m = 5,  k = 1  ⇒ 5 candidates        instant
n = 12,  m = 100, k = 6 ⇒ 10¹² candidates     ~3 hours
n = 10⁵, m = 100, k = n ⇒ 100^(10⁵) = 10^200000
Java ≈ 10⁸ ops/s ⇒ dead at about k = 4
```

**Read it as:** unknown slots multiply, so the search is exponential
in the number of zeros, and the worst case is an input that is all
zeros — the cheapest-looking line in the file.

- `k` — the count of zeros in the input; the worst case is the
  all-zeros line, the cheapest-looking input in the file

**A tempting shortcut that is wrong.** "Count each zero-run
independently and multiply." Runs are independent *given their
endpoints*, but a run touching an array end is a separate case, so you
rebuild this DP with more edge cases. Do the sweep — all the future
needs from the past is the previous value, a state of size `m`.

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[i][v] = number of valid prefixes of length i
                      whose last element equals v
transition dp[i][v] = dp[i-1][v-1] + dp[i-1][v]
                                   + dp[i-1][v+1]
           but only for v allowed at position i:
             x[i] == 0  -> every v in 1..m
             x[i] != 0  -> only v == x[i]
base       dp[1][v] = 1 for every allowed v at position 1
answer     sum over v = 1..m of dp[n][v]
order      i ascending; within a row, v in any order
```

**Read it as:** to end a prefix of length `i` at value `v`, the
previous element was `v-1`, `v` or `v+1`, so add those three counts —
and drop the whole row entry if the description forbids `v` here.

- out-of-range terms (`v-1 = 0`, `v+1 = m+1`) are read as `0`; pad the
  array with a slot on each side and every boundary case disappears
- a known `xᵢ` does not add work, it *removes* it: the row has one
  live cell

**One step of the transition:**

```
 position i-1        position i
   dp[v-1] ─────┐
   dp[v]   ─────┼────▶  dp[v]   (if v is allowed here)
   dp[v+1] ─────┘

 three in-arrows because |a_i - a_{i-1}| <= 1;
 a fixed x[i] zeroes every row cell except v = x[i]
```

**The table for the sample**, `n = 3`, `m = 5`, `x = [2, 0, 2]`:

```
              v=1  v=2  v=3  v=4  v=5
            ┌────┬────┬────┬────┬────┐
 i=1  x=2   │  0 │  1 │  0 │  0 │  0 │
            ├────┼────┼────┼────┼────┤
 i=2  x=0   │  1 │  1 │  1 │  0 │  0 │
            ├────┼────┼────┼────┼────┤
 i=3  x=2   │  0 │  3 │  0 │  0 │  0 │
            └────┴────┴────┴────┴────┘
                   ▲
          row sum = 0+3+0+0+0 = 3   ✓
```

**Read it as:** row 1 is pinned to `v = 2`. Row 2 is free, and the
single unit of weight at `v = 2` spreads to `v ∈ {1,2,3}`. Row 3 is
pinned back to `v = 2` and collects all three neighbours,
`1 + 1 + 1 = 3`.

**The steps.**

1. Allocate two `int[m+2]` rows, so index `0` and `m+1` exist and
   stay zero. Seed row 1 from `x₁`: one live cell if known, all `m`
   if not.
2. For `i = 2 … n`: clear `cur`, then for every `v` allowed at `i` set
   `cur[v] = prev[v-1] + prev[v] + prev[v+1]` mod `10⁹ + 7`; swap.
3. Print the sum of the last row, mod `10⁹ + 7`.

**Invariant.** After processing position `i`, `prev[v]` is the number
of ways to fill positions `1 … i` consistently with the description
and with `aᵢ = v`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());

        int[] x = new int[n];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            x[i] = Integer.parseInt(st.nextToken());
        }

        // pad by 1 on each side: v-1 and v+1 are always legal
        int[] prev = new int[m + 2];
        int[] cur = new int[m + 2];

        if (x[0] == 0) {
            for (int v = 1; v <= m; v++) prev[v] = 1;
        } else {
            prev[x[0]] = 1;
        }

        for (int i = 1; i < n; i++) {
            Arrays.fill(cur, 0);
            int lo = x[i] == 0 ? 1 : x[i];
            int hi = x[i] == 0 ? m : x[i];
            for (int v = lo; v <= hi; v++) {
                int t = prev[v - 1] + prev[v];
                if (t >= MOD) t -= MOD;            // both < MOD
                t += prev[v + 1];
                if (t >= MOD) t -= MOD;
                cur[v] = t;
            }
            int[] tmp = prev; prev = cur; cur = tmp;
        }

        long ans = 0;
        for (int v = 1; v <= m; v++) ans += prev[v];
        System.out.println(ans % MOD);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Fill and check | `O(mᵏ · n)` | `O(n)` | **TLE** past `k ≈ 4` |
| Full 2-D table | `O(n·m)` | `O(n·m)` | Accepted, 40 MB |
| Two rolling rows | `O(n·m)` | `O(m)` | **Accepted**, `10⁷` steps |

---

## 7. Gotchas

- **Pad the value array.** Without slots at `0` and `m+1`, the reads
  `prev[v-1]` at `v = 1` and `prev[v+1]` at `v = m` are out of
  bounds. Two extra ints remove every boundary `if`.
- **Clear `cur` each row.** Without `Arrays.fill(cur, 0)` the stale
  counts in forbidden cells leak forward — the bug that survives the
  sample and fails a later test.
- **A known `xᵢ` restricts the row, it does not skip the step.** You
  still sum three predecessors — just for one `v`.
- **Sum the final row in a `long`.** 100 values each below `10⁹ + 7`
  reach `10¹¹`; an `int` accumulator overflows. Toolkit trap 3.
- **The answer can be `0`.** `2 5 / 1 5` answers 0 — the fixed values
  differ by 4 and the table simply empties out.
- **`n = 1` is legal.** The transition loop never runs: the answer is
  `1` for a known value, `m` for an unknown one.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you name the state before
  writing code. "Position and last value" is the answer; starting
  from runs of zeros gives a correct but fragile case analysis.
- **The follow-up they ask next.** "Neighbours may differ by at most
  `d`." The transition becomes a window sum of width `2d+1`; keep a
  prefix-sum of the previous row and each cell stays `O(1)`.
- **The scaling follow-up.** "`n ≤ 10¹⁸`, all unknown." The
  transition is a fixed linear map — an `m × m` tridiagonal matrix
  raised to `n-1`, `O(m³ log n)`. Same escape hatch as problems 01
  and 03.
- **Where the pattern transfers.** Knight Dialer (LC 935) swaps the
  path graph for a keypad adjacency; Student Attendance Record II
  (LC 552) enriches the state. "States, transitions, pinned steps" is
  the whole template.
