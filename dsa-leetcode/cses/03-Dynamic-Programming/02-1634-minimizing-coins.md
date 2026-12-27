# 02. Minimizing Coins

> **CSES 1634** · [Task page](https://cses.fi/problemset/task/1634)
> **Difficulty** ★★☆☆☆ · **Pattern** Unbounded knapsack, minimise
> **LeetCode cousin** Coin Change (LC 322) — the same problem, smaller
> bounds
> **Harness** BufferedReader is fine

---

## 1. The problem

You have `n` coin denominations and an unlimited supply of each. Form
the sum `x` using as few coins as possible and print that count. If no
combination of the coins reaches `x` exactly, print `-1`.

**Input.** Line 1: `n` and `x`. Line 2: the `n` distinct coin values
`c₁ … cₙ`.

**Output.** One integer: the minimum number of coins, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (coin types) | `1 ≤ n ≤ 100` |
| `x` (target sum) | `1 ≤ x ≤ 10⁶` |
| `cᵢ` (coin value) | `1 ≤ cᵢ ≤ 10⁶` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
3 11
1 5 7

Output
3
```

`5 + 5 + 1 = 11` uses three coins. No pair works: `7 + 1 = 8` falls
short and `7 + 5 = 12` overshoots.

---

## 2. What is really being asked

**This is the minimise variant of unbounded coin change.** Four things
pin a coin-change problem down: unbounded vs 0/1 (may you reuse a
coin?), and count vs minimise (how many ways, or how few coins?). This
one is **unbounded · minimise**. Its neighbours in this folder —
1635 and 1636 — are the two counting flavours.

**"Unlimited supply" is the whole structural claim.** It makes the
state one-dimensional: only the remaining sum matters, never which
coins you spent or in what order. So `dp[s]` reads `dp[s - c]` from
the *same* table, with no "coins considered so far" axis — unlike
Book Shop (problem 07), where each item exists once and that second
axis is mandatory.

**Greedy is the trap, not the solution.** Taking the largest coin that
fits is correct for real currency systems, which are designed to be
*canonical*, and wrong for arbitrary sets. The sample's own coins
break it — see section 3. That observation is what the interviewer is
fishing for.

---

## 3. Brute force

**Idea A — greedy, which is fast and wrong.** Repeatedly take the
largest coin `≤` the remaining sum. Run it on the sample's coin set
`{1, 5, 7}` with `x = 10`:

```
greedy:  10 → take 7 → 3 → take 1,1,1     = 4 coins
optimal: 10 → 5 + 5                       = 2 coins
```

**Read it as:** greedy commits to the 7 and strands a remainder of 3
that only 1-coins can clear, while the optimal answer never touches
the largest coin at all. Greedy is provably correct only for canonical
coin systems, and CSES hands you non-canonical ones on purpose.

- *canonical* — a set where greedy is optimal for every target:
  `{1, 5, 10, 25}` is, `{1, 5, 7}` is not

**Idea B — exhaustive recursion, right and hopeless.**
`f(s) = 1 + min over coins c ≤ s of f(s - c)`, with `f(0) = 0`.

**Cost.** Time `O(nᵈ)` with `d = x / c_min`, space `O(d)` stack.

```
coins {1,5,7}, x = 30  ⇒  ~3³⁰ ≈ 2.1 × 10¹⁴ nodes
Java ≈ 10⁸ ops/s        ⇒  ~24 days
and the real bound is n = 100, x = 10⁶
```

**Read it as:** branching is the number of coin types and depth is the
target over the smallest coin, so the tree is exponential in the
*target*, not the input size. But `f` has only `x + 1` distinct
arguments — cache them and the exponential collapses to a product.

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[s] = fewest coins summing to exactly s
                   (INF if s is unreachable)
transition dp[s] = min over coins c <= s of dp[s-c] + 1
base       dp[0] = 0        (zero coins make zero)
answer     dp[x], printed as -1 if it is still INF
order      s ascending, 0 -> x  (a coin never grows
           the sum, so dp[s-c] is already final)
```

**Read it as:** to land on `s`, some coin was laid down last; try each
coin as that last one and keep the cheapest way to have reached the sum
just before it.

- `INF` — the unreachable sentinel; use `x + 1`, since a real answer
  never exceeds `x` and `x + 1` cannot overflow when you add 1
- unbounded reuse is expressed by reading `dp[s - c]` from the **same**
  table, not a previous coin's row

**The table for the sample** — coins `{1, 5, 7}`, `x = 11`:

```
 s     │ 0  1  2  3  4  5  6  7  8  9 10 11
───────┼────────────────────────────────────
 dp[s] │ 0  1  2  3  4  1  2  1  2  3  2  3
       ▲                                   ▲
     base                               answer

dp[5]  = min( dp[4]+1, dp[0]+1 )          = 1   (one 5)
dp[10] = min( dp[9]+1, dp[5]+1, dp[3]+1 ) = 2   (5+5)
dp[11] = min( dp[10]+1, dp[6]+1, dp[4]+1 ) = 3  ✓
```

**Read it as:** `dp[11]` picks its cheapest predecessor, `dp[10] = 2`,
and pays one more coin. The 7-coin route through `dp[4] = 4` costs 5
and loses — the greedy answer, beaten inside the table.

**Loop order is performance here, not correctness.** Both nestings are
correct; only one is cache-friendly.

```
sum outer:  dp[s-c] jumps by c, which can be 10⁶
            ⇒ one cache miss per coin per sum
coin outer: dp[s] and dp[s-c] both walk forward
            ⇒ two sequential streams, prefetcher wins
```

**Read it as:** at `n·x = 10⁸` inner steps you stay inside the budget
only if memory is sequential — put the coin loop **outside**.

**The steps.**

1. Allocate `int[x+1]`, fill with `INF = x + 1`, set `dp[0] = 0`.
2. For each coin `c`, sweep `s` from `c` to `x` and relax
   `dp[s] = min(dp[s], dp[s-c] + 1)`.
3. Print `dp[x]`, or `-1` if it is still `INF`.

**Invariant.** After the first `k` coins, `dp[s]` is the fewest coins
summing to `s` using only those `k` denominations — the forward sweep
within one coin already allows any multiplicity of it.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int x = Integer.parseInt(st.nextToken());

        int[] coins = new int[n];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            coins[i] = Integer.parseInt(st.nextToken());
        }

        final int INF = x + 1;        // beats any real answer
        int[] dp = new int[x + 1];
        Arrays.fill(dp, INF);
        dp[0] = 0;

        // coin outer, sum inner -> sequential memory access
        for (int i = 0; i < n; i++) {
            int c = coins[i];
            for (int s = c; s <= x; s++) {
                int cand = dp[s - c] + 1;
                if (cand < dp[s]) dp[s] = cand;
            }
        }

        System.out.println(dp[x] == INF ? -1 : dp[x]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Greedy | `O(x / c_min)` | `O(1)` | **Wrong answer** |
| Plain recursion | `O(n^(x/c_min))` | `O(x)` | **TLE** past `x ≈ 30` |
| Memoised recursion | `O(n·x)` | `O(x)` | **Stack overflow** |
| Bottom-up sweep | `O(n·x)` | `O(x)` | **Accepted**, `10⁸` steps |

---

## 7. Gotchas

- **`INF` must not overflow.** With `Integer.MAX_VALUE` as sentinel,
  `dp[s-c] + 1` wraps to `Integer.MIN_VALUE`, wins every `min` and
  poisons the table. Use `x + 1`, or guard on `dp[s-c] != INF`.
- **Print `-1`, not `INF`.** `{4, 6}` with `x = 7` is unreachable and
  the checker wants exactly `-1`.
- **Coins larger than `x` exist.** Start the inner loop at `s = c`; a
  loop from `s = 0` is an `ArrayIndexOutOfBoundsException`.
- **Loop order decides TLE.** `10⁸` relaxations with a scattered
  `dp[s-c]` read is measurably slower than two sequential streams.
  Same complexity, different verdict.
- **No `long`, and no `HashMap`.** The answer is at most `x`, so
  `int` is right; a `HashMap<Integer,Integer>` memo is toolkit
  trap 6 and costs an order of magnitude. `n·x = 10⁸` is the
  tightest budget in this category — primitives only.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you reach for greedy, and
  whether you can *break* it on the spot. Having `{1,5,7}, x = 10`
  memorised is worth more than the DP itself: it shows you test your
  own claims.
- **The follow-up they ask next.** "Print the actual coins." Keep a
  parallel `int[] from` recording which coin relaxed each cell and
  walk back from `x` to `0` — the standard "solution, not value"
  extension.
- **The variant they pivot to.** "Each coin may be used at most once."
  That flips it to 0/1 knapsack and the sum loop must run
  **backwards** so a coin cannot be re-consumed in its own sweep —
  the exact trick used in problem 07, Book Shop.
- **Where the pattern transfers.** Coin Change (LC 322) is this with
  `x ≤ 10⁴`; Perfect Squares (LC 279) is this with the coin set
  `{1, 4, 9, …}` generated on the fly.
