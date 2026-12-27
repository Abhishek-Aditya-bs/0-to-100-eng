# 31. Hamiltonian Flights

> **CSES 1690** · [Task page](https://cses.fi/problemset/task/1690)
> **Difficulty** ★★★★☆ · **Pattern** Bitmask DP over subsets
> **LeetCode cousin** LC 847 Shortest Path Visiting All Nodes — same
> `dp[subset][endpoint]` table, minimising instead of counting
> **Harness** BufferedReader is fine

---

## 1. The problem

There are `n` cities and `m` one-way flights. Count the routes from
city `1` to city `n` that visit **every city exactly once** — a
directed Hamiltonian path from `1` to `n`. Print the count modulo
`10⁹ + 7`.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
flight from city `a` to city `b`.

**Output.** One integer: the number of such routes, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 20` |
| `m` | `1 ≤ m ≤ n²` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 6
1 2
1 3
2 3
3 2
2 4
3 4

Output
2
```

The two routes are `1→2→3→4` and `1→3→2→4`. `1→2→4` is a legal walk
but visits only three of the four cities, so it does not count.

---

## 2. What is really being asked

**`n ≤ 20` is the whole problem statement.** Counting Hamiltonian
paths is #P-hard; there is no polynomial algorithm and nobody expects
one. The bound `20` is a signal flare: `2²⁰ ≈ 10⁶`, which is the
budget line for subset DP in 00-Java-Toolkit.md §5. When you see `n`
in the range 15-22 on a path/tour problem, the answer is always
"exponential in `n`, but `2ⁿ` rather than `n!`".

**The state is (set of visited cities, current city).** The key
observation is that the *order* in which you visited the first `k`
cities does not affect what you can do next — only *which* cities they
were and where you are standing. That collapses `k!` histories into
one state. This is the same compression as memoising a recursion on
its arguments instead of its call path.

**So `dp[mask][v]` = the number of routes that start at city `1`, have
visited exactly the cities in `mask`, and currently stand at `v`.**
The answer is `dp[all ones][n]`. Every other entry of the full mask —
routes that covered everything but ended somewhere else — is discarded.

**The counting is trivial once the state is right.** No cleverness in
the transition: extend by one unvisited neighbour and add. All of the
difficulty in this problem is in believing that a `10⁶ × 20` table is
an acceptable thing to build.

---

## 3. Brute force

**The honest first idea: enumerate orderings.** A route is a
permutation of the cities that starts at `1` and ends at `n`. Generate
all `(n − 2)!` orderings of the middle cities and check each
consecutive pair against the adjacency matrix.

**Cost.** Time `O((n − 2)! · n)`, space `O(n)`.

```
n = 20  ⇒  18! = 6 402 373 705 728 000 ≈ 6.4·10¹⁵ orderings
Java does ~10⁸ simple ops/s  ⇒  ~2 000 years  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the factorial counts *histories*, and there are
astronomically more histories than there are (set, endpoint) pairs.

- `18!` — orderings of the 18 cities strictly between `1` and `n`
- `2²⁰ · 20 ≈ 2.1·10⁷` — the size of the DP table that replaces them

**Why the ratio is so violent.** `6.4·10¹⁵ / 2.1·10⁷ ≈ 3·10⁸`. Every
DP cell is doing the work of three hundred million permutations,
because the only thing a prefix can tell the future is its *set* and
its *last city*. Say exactly that sentence in an interview — it is the
whole justification for the state design.

---

## 4. Optimal approach

Number the cities `0 … n−1` so city `k` is bit `k` of an `int` mask.
Keep `adj[v]` as a **bitmask of v's out-neighbours**, so "neighbours I
have not visited yet" is the single instruction `adj[v] & ~mask`.

```
    dp[mask][v]    ──── flight v→u, u ∉ mask ────▶  dp[mask|1<<u][u]

    ┌────────────┐                            ┌────────────────┐
    │ routes     │           += cur           │ routes that    │
    │ covering   │ ─────────────────────────▶ │ also cover u   │
    │ mask,      │                            │ and end at u   │
    │ ending v   │                            └────────────────┘
    └────────────┘
```

Trace on the sample (`n = 4`, bits `0..3` for cities `1..4`):

```
mask       bits   ends   count   route(s) behind it
{1}        0001     1      1     start
{1,2}      0011     2      1     1→2
{1,3}      0101     3      1     1→3
{1,2,3}    0111     3      1     1→2→3
{1,2,3}    0111     2      1     1→3→2
{1,2,4}    1011     4      1     1→2→4      mask ≠ full → dead
{1,3,4}    1101     4      1     1→3→4      mask ≠ full → dead
{1,2,3,4}  1111     4      2     1→2→3→4, 1→3→2→4     ← answer
```

**Read it as:** two partial routes that covered the same set and
stopped at the same city are interchangeable from here on, so they
share one cell and their counts add.

- `mask` — a 20-bit set of visited cities, bit `k` = city `k+1`
- `full = (1 << n) − 1` — every city visited
- `adj[v] & ~mask` — out-neighbours of `v` still unvisited

**Steps.**

1. Read edges into `adj[a] |= 1 << b`, zero-indexed.
2. `dp[1][0] = 1` — the empty route standing on city `1`.
3. Iterate `mask` in increasing numeric order. This is a valid
   topological order *for free*: a transition only ever sets a bit, so
   the target mask is strictly larger than the source mask.
4. Skip any `mask` without bit `0` — city `1` is always visited, so
   half the table is unreachable and never needs touching.
5. For each set bit `v` of `mask` with `dp[mask][v] ≠ 0`, and each bit
   `u` of `adj[v] & ~mask`, do `dp[mask|1<<u][u] += dp[mask][v]`
   modulo `10⁹ + 7`.
6. Never expand from `v = n−1`: the route must *stop* at city `n`.
7. Print `dp[full][n−1]`.

**Invariant.** When `mask` is reached in the outer loop, every route
covering exactly `mask` has already been counted into `dp[mask][·]`,
because every predecessor mask is numerically smaller.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());

        int[] adj = new int[n];      // adj[v] = bitmask of heads
        for (int i = 0; i < m; i++) {
            st = new StringTokenizer(br.readLine());
            int a = Integer.parseInt(st.nextToken()) - 1;
            int b = Integer.parseInt(st.nextToken()) - 1;
            adj[a] |= 1 << b;
        }

        int full = (1 << n) - 1;
        // flat int[] table: dp[mask * n + v], 84 MB at n = 20
        int[] dp = new int[(1 << n) * n];
        dp[1 * n + 0] = 1;           // stand on city 1, nothing else

        for (int mask = 1; mask <= full; mask++) {
            if ((mask & 1) == 0) continue;   // city 1 always in
            int base = mask * n;
            int bits = mask;
            while (bits != 0) {
                int v = Integer.numberOfTrailingZeros(bits);
                bits &= bits - 1;            // clear lowest set bit
                int cur = dp[base + v];
                if (cur == 0) continue;
                if (v == n - 1) continue;    // route must stop at n
                int cand = adj[v] & ~mask;   // unvisited neighbours
                while (cand != 0) {
                    int u = Integer.numberOfTrailingZeros(cand);
                    cand &= cand - 1;
                    int j = (mask | (1 << u)) * n + u;
                    dp[j] = (int) ((dp[j] + (long) cur) % MOD);
                }
            }
        }
        System.out.println(dp[full * n + (n - 1)]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 20 |
|---|---|---|---|
| Enumerate permutations | `O(n! · n)` | `O(n)` | `6.4·10¹⁵` — TLE |
| Subset DP, dense loops | `O(2ⁿ · n²)` | `O(2ⁿ · n)` | `4.2·10⁸` — tight |
| Subset DP, bit tricks | `O(2ⁿ · n²)` | `O(2ⁿ · n)` | `~5·10⁷` — AC |

The last two rows share a complexity class and differ by an order of
magnitude in practice. Skipping masks without bit `0` halves the work;
iterating only *set* bits of `mask` and only *unset* bits of
`adj[v] & ~mask` cuts the rest, because an average mask contributes
`10 × 10` pairs rather than `20 × 20`.

Memory: `2²⁰ × 20` ints = `2.1·10⁷ × 4 B ≈ 84 MB`, comfortably inside
512 MB. Using `long[]` instead would be 168 MB — still legal, but
there is no reason: every value is already reduced mod `10⁹ + 7` and
fits an `int`.

---

## 7. Gotchas

- **Store the table as `int[]`, add in `long`.** `dp[j] + cur` with
  both near `10⁹ + 6` reaches `2·10⁹`, which overflows `int` by a
  hair. The cast `(dp[j] + (long) cur) % MOD` is trap 3 in
  00-Java-Toolkit.md in its smallest possible form — one missing cast
  and you get a negative count on a large test.
- **One flat `int[]`, not `int[1<<20][20]`.** A 2-D array is one
  million separate objects with one million headers: roughly 100 MB of
  pure overhead plus terrible locality. `mask * n + v` is the whole
  fix.
- **Do not expand out of city `n`.** Without the `v == n-1` guard the
  DP happily routes *through* the destination and on to other cities.
  Those states can still reach the full mask ending elsewhere, so they
  do not corrupt the printed answer — but they do burn time, and if
  you ever reuse this table for "count Hamiltonian paths from 1 to
  anywhere" the bug becomes visible.
- **Increasing numeric order over masks is already topological.**
  Every transition adds a bit, so `mask | 1<<u > mask`. No sorting, no
  recursion, no memo map — this is why the iterative form is both
  shorter and faster than a recursive memoised one here.
- **Recursion depth is a non-issue for once.** The path is at most 20
  cities deep, so even a recursive memoised version is safe on the
  default stack. This is the rare graph problem in this folder where
  §4.3 of the toolkit does not apply — and worth noticing, because the
  binding constraint here is *memory*, not stack.
- **The adjacency is a set, not a multiset.** `adj[a] |= 1 << b` drops
  a repeated flight `a→b`. The DP counts routes as sequences of
  cities, which is the intended reading.

---

## 8. Interview angle

- **The probe is "what does `n ≤ 20` tell you?"** The expected answer
  is instant: `2ⁿ` states are affordable, `n!` are not, so design a
  state indexed by a subset. Candidates who start describing pruned
  backtracking have missed the signal the constraint was there to send.
- **Expect "why is (set, endpoint) enough?"** Because the future of a
  partial route depends only on which cities remain and where you
  stand. That is the Markov property of the walk, and naming it is the
  difference between having memorised bitmask DP and understanding it.
- **Expect the memory follow-up.** `2ⁿ · n` cells is the first thing
  that breaks as `n` grows: at `n = 24` it is 1.6 GB. The standard
  answers are an `int[]` instead of `long[]`, indexing only masks
  containing the start bit (halves it), or switching to
  inclusion-exclusion counting for Hamiltonian paths in `O(2ⁿ · n)`
  time with `O(n)` memory.
- **Transfers to** LC 847 Shortest Path Visiting All Nodes (BFS over
  the identical state space), LC 943 Find the Shortest Superstring,
  and LC 1494 Parallel Courses II — all the same `dp[mask][·]` shape.
