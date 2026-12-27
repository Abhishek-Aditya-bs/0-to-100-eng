# 05. Removing Digits

> **CSES 1637** · [Task page](https://cses.fi/problemset/task/1637)
> **Difficulty** ★★☆☆☆ · **Pattern** Min-steps DP over integer values
> **LeetCode cousin** Perfect Squares (LC 279) — same "fewest moves to
> reach 0" shape, but there the move set is fixed
> **Harness** BufferedReader is fine

---

## 1. The problem

You have an integer `n`. In one move you subtract one of the digits
that currently appear in `n`. Repeat until you reach `0`, and report
the minimum number of moves.

**Input.** One line with a single integer `n`.

**Output.** One integer: the minimum number of moves.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
27

Output
5
```

One optimal run is `27 → 20 → 18 → 10 → 9 → 0`: subtract 7, then 2,
then 8, then 1, then 9. Five moves, and no shorter run exists.

---

## 2. What is really being asked

**This is a shortest path, and the graph is already topologically
sorted.** Build a graph whose nodes are `0 … n` and whose edges are
`v → v - d` for each nonzero digit `d` of `v`. Every edge costs 1 and
every edge strictly decreases the value, so the graph is a DAG whose
topological order is just the natural order of the integers.

**That is why a DP works instead of a BFS.** A generic unweighted
shortest path needs a queue. Here the "visit nodes in order of
distance" discipline is unnecessary — sweeping `v` upward from `0`
guarantees that every predecessor `v - d` is already final, because
`d ≥ 1`. The queue collapses into a `for` loop.

**The move set depends on the state.** That is the only unusual
feature. In Perfect Squares the legal subtractions are the same
everywhere; here they are the digits of `v`, so the out-degree is at
most 7 (a number below `10⁶` has at most 7 digits) and the edge list
is recomputed per node. It costs nothing — 7 is a constant.

**Termination is never in doubt.** Any `v ≥ 1` has at least one
nonzero digit, so every node has an outgoing edge and every step
strictly decreases `v`. There is no "impossible" branch to print.

---

## 3. Brute force

**The honest first idea.** Recurse: `f(v) = 1 + min over nonzero
digits d of v of f(v - d)`, with `f(0) = 0`. No memo.

**Cost.** Time `O(bᵈ)` with branching `b` up to 7 and depth `d` up to
about `n / 9`, space `O(d)` stack.

```
n = 10⁶   ⇒ depth up to ~1.1 × 10⁵ subtractions
branching ≈ 3 distinct nonzero digits on average
nodes ≈ 3^(10⁵)                (a 47000-digit number)
Java ≈ 10⁸ ops/s ⇒ never
```

**Read it as:** the tree re-derives the answer for the same value once
per path that reaches it, and the number of such paths is exponential
in the depth. There are only `n + 1` distinct values, so almost all of
that work is duplicated.

- `b` — branching factor, the count of *distinct* nonzero digits
- depth is `n / 9` at worst because 9 is the largest possible step

**The other tempting idea — greedy — is actually correct here, and
that is the trap.** "Always subtract the largest digit" gives 5 on the
sample, and a brute-force comparison over **every** `n` from 1 to
`10⁶` finds zero disagreements with the DP. So greedy passes.

But you cannot *prove* that at a whiteboard in two minutes, and the
DP is `O(7n)` — cheap enough that there is no reason to gamble. Say
out loud: "greedy looks right and I believe it, but I will not defend
it under time pressure; the DP costs `7·10⁶` operations."

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[v] = fewest moves to take v down to 0
transition dp[v] = 1 + min over nonzero digits d of v
                       of dp[v - d]
base       dp[0] = 0
answer     dp[n]
order      v ascending, 1 -> n  (d >= 1, so v-d < v
           is always already final)
```

**Read it as:** to clear `v` you must spend one move on some digit it
currently shows, so pay 1 and take the cheapest value you can land on.

- only **nonzero** digits are legal moves; subtracting a 0 loops
  forever and must be skipped, not merely ignored
- the digits are read off `v` itself, so the edge set changes per cell

**The edges out of one node:**

```
        v = 27      digits {2, 7}
                     │
        ┌────────────┴────────────┐
        ▼                         ▼
   27 - 2 = 25               27 - 7 = 20
   dp[25] = 5                dp[20] = 4      ◀── cheaper
        │                         │
        └──────── dp[27] = 1 + min(5, 4) = 5

 the 0 in a number like 20 is NOT an edge:
 20 has one legal move, subtract 2
```

**The table for the sample**, `dp[0 … 27]`:

```
  v │  0  1  2  3  4  5  6  7  8  9
 dp │  0  1  1  1  1  1  1  1  1  1
────┼──────────────────────────────
  v │ 10 11 12 13 14 15 16 17 18 19
 dp │  2  3  3  3  3  3  3  3  3  3
────┼──────────────────────────────
  v │ 20 21 22 23 24 25 26 27
 dp │  4  4  5  5  5  5  5  5      ◀ dp[27] = 5 ✓
```

**Read it as:** every one-digit value clears in a single move, so the
first row is all 1s. `dp[10] = 2` because 10's only legal digit is 1,
forcing `10 → 9 → 0`. From 11 to 19 the best move is always the second
digit, which lands on 10, giving `1 + dp[10] = 3`.

The winning predecessor of 27 is `dp[20] = 4`, i.e. subtract the 7 —
which is exactly the sample's first move.

**The steps.**

1. Allocate `int[n+1]`; `dp[0] = 0`.
2. For `v = 1 … n`: peel digits with `t % 10`, `t /= 10`; for each
   nonzero digit `d`, track `min dp[v-d]`; store `min + 1`.
3. Print `dp[n]`.

**Invariant.** When the sweep reaches `v`, `dp[0 … v-1]` are final
optimal move counts; since every legal move lands strictly below `v`,
the cell can be closed immediately and never revisited.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int[] dp = new int[n + 1];
        // dp[0] = 0 by default

        for (int v = 1; v <= n; v++) {
            int best = Integer.MAX_VALUE;
            for (int t = v; t > 0; t /= 10) {
                int d = t % 10;
                if (d == 0) continue;        // 0 is not a move
                int prev = dp[v - d];
                if (prev < best) best = prev;
            }
            dp[v] = best + 1;                // best is always set
        }

        System.out.println(dp[n]);
    }
}
```

---

## 6. Complexity

`D = 7` is the digit count of the largest input.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Plain recursion | `O(3^(n/9))` | `O(n)` stack | **TLE**, and overflows |
| Greedy | `O(n/9 · D)` | `O(1)` | Passes, unproven |
| BFS from 0 | `O(n·D)` | `O(n)` | Accepted, needless queue |
| DP sweep | `O(n·D)` | `O(n)` | **Accepted**, `7·10⁶` steps |

---

## 7. Gotchas

- **Skip digit `0`.** `v - 0 = v` is a self-loop: it reads `dp[v]`
  while computing `dp[v]`, which in Java silently returns the default
  `0` and makes you print `1` for every input. This is the bug in
  this problem.
- **`best` is always assigned.** Every `v ≥ 1` has a nonzero digit, so
  `best + 1` never overflows from `Integer.MAX_VALUE`. That argument
  is worth stating — with a different move set it would be false and
  you would need an `INF` guard.
- **Sweep upward, not downward.** `dp[v]` reads smaller indices, so
  descending order reads cells that are still zero.
- **`n = 1` prints `1`**, and the loop body runs exactly once. Check
  the smallest input before submitting.
- **Answers get large.** `dp[10⁶] = 128207` — not a "handful of
  steps" problem, though it fits an `int` easily.
- **Do not memoise recursively.** Depth reaches `10⁵` frames against
  a ~512 kB default stack. Toolkit trap 5.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you recognise a shortest
  path in disguise. Saying "nodes are values, edges are digit
  subtractions, all weights 1, and the graph is a DAG so BFS
  degenerates into a forward sweep" is the answer that gets a nod.
- **The follow-up they ask next.** "Is greedy optimal?" The
  professional answer names both halves: it agrees with the DP for
  every `n ≤ 10⁶`, and you would still ship the DP because the proof
  is not obvious and the DP costs `7·10⁶` operations. Confidence
  without a proof is the failure mode here.
- **The scaling follow-up.** "`n ≤ 10¹⁸`." The `O(n)` table dies and
  you need digit DP — state over (digit position, carry / borrow
  structure) rather than over the value itself. That is the natural
  bridge to the hard end of this category.
- **Where the pattern transfers.** Perfect Squares (LC 279), Coin
  Change (LC 322) and Jump Game II (LC 45) are all "fewest moves on a
  value line" — one loop once you see the DAG.
