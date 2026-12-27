# 15. Removal Game

> **CSES 1097** · [Task page](https://cses.fi/problemset/task/1097)
> **Difficulty** ★★★★☆ · **Pattern** Minimax interval DP on a range
> **LeetCode cousin** Predict the Winner — LC 486
> **Harness** BufferedReader is fine

## 1. The problem

A list of `n` numbers lies on the table. Two players alternate turns;
on each turn a player removes either the **first** or the **last**
number and adds it to their score. Both players play optimally — each
one maximises their **own** final score. Print the first player's
score.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** One integer: the maximum score of the first player.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| `xᵢ` | `−10⁹ ≤ xᵢ ≤ 10⁹` |
| Max abs total | `5000 · 10⁹ = 5·10¹²` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
4 5 1 3

Output:
8
```

Player 1 takes the `3` from the right; player 2 must choose between
`4` and `1` and takes `4`; player 1 then takes `5`. Score `3 + 5 = 8`,
and taking the `4` first would have scored only `7`.

## 2. What is really being asked

**The remaining numbers are always a contiguous range.** Removals only
happen at the two ends, so after any number of turns the state is a
window `[i, j]` of the original array. That is `n²/2` states, not `2ⁿ`
subsets — the whole reason this problem is tractable.

**"Both play optimally" means minimax.** Your opponent is not random
and not adversarial-in-general; they run the same maximisation you do
on the smaller window you leave behind. So a move's value is its
number *minus* whatever the opponent then extracts.

**Track the difference, not the score.** Let `dp[i][j]` be the best
achievable value of `(my score − their score)` on window `[i, j]` for
whoever moves first there. This one substitution removes the need to
remember whose turn it is and the running totals: the recurrence
becomes symmetric, and the final scores drop out of one identity:

```
my score = (total + diff) / 2
```

**Read it as:** the two scores add up to the fixed total and differ by
`diff`, so each is recoverable by the sum-and-difference trick.

- `total` — the sum of all `n` numbers, fixed before the game starts
- `diff` — `dp[0][n-1]`, the optimal difference for player 1
- `total + diff` is always even, so the division is exact

## 3. Brute force

**The honest first idea.** Recurse over the game tree: at each state
try both ends, let the opponent do the same, no memo.

```
f(i, j) = best difference for the player to move on [i, j]
        = max( x[i] - f(i+1, j),  x[j] - f(i, j-1) )
```

**Cost.** Time `O(2ⁿ)`, space `O(n)`.

```
n = 5000  ⇒  2⁵⁰⁰⁰ leaves
n = 40    ⇒  2⁴⁰ ≈ 1.1·10¹² calls
Java does ~10⁸ simple ops/s  ⇒  ~3 hours at n = 40  ⇒  TLE
```

Unusable past `n ≈ 30`, yet there are only `12.5·10⁶` distinct
windows — the tree revisits the same `(i, j)` exponentially often.

**A greedy is wrong, and the sample is the counterexample.** "Take the
larger end" grabs the `4` from `4 5 1 3`, the opponent answers `5`,
and player 1 finishes with `4 + 3 = 7`. The optimal opening is the
smaller end, `3`, which denies the opponent the `5`.

## 4. Optimal approach

**Every state is a window, every move shrinks it by one.**

```
   take x[i]                take x[j]
  ┌───────────────┐        ┌───────────────┐
  │ i  i+1 ... j  │        │ i ...  j-1  j │
  └─┬─────────────┘        └─────────────┬─┘
    │ gain x[i]                  gain x[j]
    ▼                                    ▼
  [i+1 .. j] now belongs      [i .. j-1] now belongs
  to the OPPONENT             to the OPPONENT
```

Because the opponent then owns the smaller window, their optimum
`dp[i+1][j]` is subtracted, not added. That sign flip is the entire
minimax content of the problem.

### The DP, stated exactly

```
state      dp[i][j] = best value of (mover's score − other's score)
                      on the window x[i..j], both playing optimally

transition dp[i][j] = max( x[i] - dp[i+1][j],
                           x[j] - dp[i][j-1] )

base       dp[i][i] = x[i]     one number left: take it

answer     player 1 score = (total + dp[0][n-1]) / 2

order      i DESCENDING (n-1 → 0), j ascending (i+1 → n-1)
           so dp[i+1][j] and dp[i][j-1] are already final
```

**Read it as:** take an end, then hand the opponent a smaller window
and subtract whatever they will win from it.

- `dp[i+1][j]` — the opponent's optimum after you take the left end
- `dp[i][j-1]` — the opponent's optimum after you take the right end

**Invariant.** `dp[i][j]` is the exact game value of window `[i, j]`:
against any opponent strategy the mover can guarantee at least
`dp[i][j]`, and against optimal play cannot exceed it.

### The table for the sample, `x = 4 5 1 3`

Only `i ≤ j` is meaningful; `total = 13`:

```
          j=0   j=1   j=2   j=3
   i=0     4     1     0    [3]   ← dp[0][3] = 3
   i=1     ·     5     4     3
   i=2     ·     ·     1     2
   i=3     ·     ·     ·     3
```

`dp[0][3] = max(x[0] − dp[1][3], x[3] − dp[0][2])`
`= max(4 − 3, 3 − 0) = 3`, so player 1 scores `(13 + 3) / 2 = 8` ✓.

### Collapsing the table to one row

`dp[i][·]` only reads row `i+1` and cells to its own left, so a single
`long[n]` suffices if you sweep `i` downwards:

```
  dp[j] holds dp[i+1][j]  before the write,
              dp[i][j]    after it
```

**Read it as:** the old value at index `j` is exactly the row below,
and `dp[j-1]` has already been refreshed to the current row.

- this matters: a full `long[5000][5000]` is 200 MB and risks MLE
- an `int[][]` is not a fix — the scores reach `5·10¹²`

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        int[] x = new int[n];
        long total = 0;
        StringTokenizer st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++) {
            x[i] = Integer.parseInt(st.nextToken());
            total += x[i];                 // up to 5·10^12: long
        }

        long[] dp = new long[n];           // one row, reused
        for (int i = n - 1; i >= 0; i--) {
            dp[i] = x[i];                  // base: dp[i][i]
            for (int j = i + 1; j < n; j++) {
                long takeLeft = x[i] - dp[j];      // dp[i+1][j]
                long takeRight = x[j] - dp[j - 1]; // dp[i][j-1]
                dp[j] = Math.max(takeLeft, takeRight);
            }
        }

        System.out.println((total + dp[n - 1]) / 2);
    }
}
```

`dp[j]` is read as row `i+1` and written as row `i` in the same
statement — the classic in-place interval-DP collapse. Sweeping `i`
upwards instead would read a row that does not exist yet.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 5000 |
|---|---|---|---|
| Game-tree recursion | `O(2ⁿ)` | `O(n)` | Dies past n ≈ 30 |
| 2D table DP | `O(n²)` | `O(n²)` | 200 MB, MLE risk |
| 1D rolling DP | `O(n²)` | `O(n)` | Accepted, 2.5·10⁷ |

`n² = 2.5·10⁷` window updates of a few `long` operations each sits
comfortably inside the `10⁸` ops/s budget.

## 7. Gotchas

- **`long` everywhere.** `5000 · 10⁹ = 5·10¹²` overflows `int` by
  three orders of magnitude, and so can a partial difference. Only the
  input values themselves are safe as `int`.
- **Sweep `i` downwards.** `dp[i][j]` needs row `i+1`; iterating `i`
  upwards reads garbage (zeros) and yields answers that are too large.
- **Values can be negative.** `−10⁹ ≤ xᵢ` is in the constraints, so do
  not "optimise" with `Math.abs`, and do not assume the first player's
  score is positive. The `(total + diff) / 2` identity still holds —
  the sum is always even, so no rounding happens.
- **This is not "take the larger end".** The sample punishes that
  greedy with `7` instead of `8`. Neither is it the parity trick from
  LC 877 — that one relies on `n` even and all values positive, both
  of which fail here.
- **Print the score, not the difference.** Forgetting the final
  `(total + diff) / 2` prints `3` for the sample.

## 8. Interview angle

- **What is probed:** the difference trick. Candidates who track both
  scores end up with a three-dimensional state (`i`, `j`, whose turn)
  and get lost; `dp[i][j] = my score − yours` collapses it to two
  dimensions and makes the recurrence a one-liner.
- **The follow-up:** "reconstruct the moves." Keep which branch won at
  each cell — that needs the full `O(n²)` table, so you trade the 1D
  collapse back for the path.
- **The second follow-up:** "three players", or "remove up to `k` from
  either end". Both break the two-player difference identity; you go
  back to storing per-player scores, and the state grows.
- **Transfers to:** LC 486 (Predict the Winner), LC 877 (Stone Game),
  LC 1140 (Stone Game II) — the whole minimax-on-an-interval family.
