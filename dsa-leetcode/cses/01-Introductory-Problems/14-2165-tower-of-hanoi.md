# 14. Tower of Hanoi

> **CSES 2165** · [Task page](https://cses.fi/problemset/task/2165)
> **Difficulty** ★★☆☆☆ · **Pattern** Classic divide-and-conquer recursion
> **LeetCode cousin** none — pure CP
> **Harness** BufferedReader is fine

## 1. The problem

Three stacks are numbered 1, 2, 3. Stack 1 starts with `n` disks,
largest at the bottom, decreasing upward. A move takes the top disk
off one stack and drops it on another, and **a larger disk may never
sit on a smaller one**. Move the whole tower to stack 3 in the fewest
possible moves, and print the moves.

**Input.** One line with the integer `n`.

**Output.** First `k`, the minimum number of moves. Then `k` lines,
each holding two integers `a b`: move the top disk of stack `a` onto
stack `b`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 16` |
| `k` | `2ⁿ − 1`, up to `65 535` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
2

Output:
3
1 2
1 3
2 3
```

Disk 1 (small) goes to the parking stack, disk 2 (large) goes straight
to the target, then disk 1 lands on top of it. Two disks cannot be
done in fewer than three moves: the large disk needs the target empty,
and the small one has to be somewhere while that happens.

## 2. What is really being asked

**The largest disk is the whole problem.** It can only move when the
target stack is empty and nothing sits on top of it — which means all
`n − 1` smaller disks must be stacked on the one remaining peg. That
single observation forces the entire structure of the solution.

**So the puzzle splits into three forced phases:** clear the small
tower off to the spare peg, move the big disk once, rebuild the small
tower on top of it. The first and third phases are the same puzzle
with `n − 1` disks and the roles of the pegs permuted.

**That is not a strategy you discover — it is the only strategy.** The
argument above is a lower-bound proof, not a heuristic, so the
recursion is both the construction and the optimality proof.

## 3. Brute force

**The honest first idea.** Model the puzzle as a graph. A state is
"which peg each disk is on" — the order within a peg is forced, since
disks are always sorted — so there are exactly `3ⁿ` states. BFS from
the start state to the goal state gives a provably shortest move
sequence without any insight at all.

**Cost.** Time `O(3ⁿ · n)` (six candidate moves per state, each needing
the top disk of two pegs), space `O(3ⁿ)` for the parent array.

```
n = 16  ⇒  3¹⁶ = 43 046 721 states
parent array: 43·10⁶ ints = ~172 MB, plus a visited array
edges: ~6 · 4.3·10⁷ = 2.6·10⁸ relaxations
Java does ~10⁸ simple ops/s  ⇒  ~3 s  ⇒  TLE (limit 1.00 s)
```

Not absurd — BFS is correct and would finish for `n ≤ 12`, so it is
worth saying out loud before replacing it. At `n = 16` it loses on
both time and memory.

**A cheaper wrong turn to avoid.** The well-known iterative rule —
"move the smallest disk one peg clockwise, then make the only other
legal move" — is genuinely optimal, but the clockwise direction
depends on the parity of `n`. Get that backwards and you emit a valid
`2ⁿ − 1`-move solution ending on the **wrong peg**.

## 4. Optimal approach

**The three phases.**

```
   phase 1                phase 2             phase 3
 ┌────────────┐        ┌────────────┐      ┌────────────┐
 │ n−1 disks  │        │  biggest   │      │ n−1 disks  │
 │  from → via│        │ from → to  │      │  via → to  │
 └────────────┘        └────────────┘      └────────────┘
   T(n−1) moves            1 move            T(n−1) moves
```

**Peg contents for `n = 3`, largest disk listed first:**

```
 start           1:[3,2,1]   2:[]        3:[]
 after phase 1   1:[3]       2:[2,1]     3:[]
 after phase 2   1:[]        2:[2,1]     3:[3]
 after phase 3   1:[]        2:[]        3:[3,2,1]
```

**Read it as:** phase 1 parks the small tower on the spare peg so the
big disk has a clear path; phase 3 replays phase 1 with the source and
spare pegs swapped.

**The move count, derived.** Let `T(n)` be the minimum number of
moves.

```
T(0) = 0
T(n) = 2·T(n−1) + 1
```

Add 1 to both sides and the recurrence becomes pure doubling:

```
T(n) + 1 = 2·(T(n−1) + 1)
         = 2ⁿ · (T(0) + 1)
         = 2ⁿ
  ⇒  T(n) = 2ⁿ − 1
```

**Read it as:** the substitution `S(n) = T(n) + 1` turns an
inhomogeneous recurrence into `S(n) = 2·S(n−1)`, whose solution is
immediate.

- `T(n)` — minimum moves for `n` disks
- `S(n)` — the shifted quantity that doubles cleanly

Check: `T(1) = 1`, `T(2) = 3` (the sample), `T(3) = 7`,
`T(16) = 65 535`.

**Why `2ⁿ − 1` is a lower bound, not just this method's cost.** The
biggest disk must move at least once. Just before it does, all `n − 1`
smaller disks sit on one peg — not the source (they would be above it)
nor the destination (larger onto smaller) — which costs `≥ T(n−1)`.
Afterwards the small tower must land on top: `≥ T(n−1)` again. So
`T(n) ≥ 2·T(n−1) + 1`, matching the construction exactly.

**Worked trace — `n = 3`, seven moves:**

```
 1 3     small disk parks on the target (it will move again)
 1 2     middle disk to the spare
 3 2     small onto middle  → phase 1 done, 1:[3] 2:[2,1]
 1 3     ★ the big disk moves, exactly once
 2 1     small disk parks on the now-empty source
 2 3     middle disk onto the big one
 1 3     small disk on top  → solved
```

**The steps.**

1. Print `k = (1 << n) − 1`.
2. Call `hanoi(n, from = 1, to = 3, via = 2)`.
3. `hanoi(d, from, to, via)`: if `d == 0` return; else
   `hanoi(d−1, from, via, to)`, emit `from to`, `hanoi(d−1, via, to,
   from)` — accumulating every line in one `StringBuilder`.

**Invariant.** Whenever `hanoi(d, from, to, via)` is entered, the top
`d` disks of peg `from` are the `d` smallest disks in the entire
puzzle — so any peg is a legal destination for them, and the recursion
never has to check the size rule.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static StringBuilder sb = new StringBuilder();

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int k = (1 << n) - 1;          // proven minimum
        sb.ensureCapacity(k * 5 + 16);
        sb.append(k).append('\n');
        hanoi(n, 1, 3, 2);
        System.out.print(sb);          // one syscall
    }

    // move the top d disks from peg 'from' to peg 'to'
    static void hanoi(int d, int from, int to, int via) {
        if (d == 0) return;
        hanoi(d - 1, from, via, to);   // park the small tower
        sb.append(from).append(' ').append(to).append('\n');
        hanoi(d - 1, via, to, from);   // rebuild it on target
    }
}
```

Recursion depth is `n ≤ 16`, so the default JVM stack is ample — trap
#5 in `00-Java-Toolkit.md §4` does not bite here. The `StringBuilder`
is pre-sized to about 330 kB so it never reallocates.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 16 |
|---|---|---|---|
| BFS over `3ⁿ` states | `O(3ⁿ · n)` | `O(3ⁿ)` | ~172 MB, ~3 s |
| Recursive construction | `O(2ⁿ)` | `O(n)` stack | 65 535 lines, passes |

`O(2ⁿ)` is optimal: the output itself has `2ⁿ − 1` lines, so no
algorithm can be asymptotically faster.

## 7. Gotchas

- **You must print `k` on its own first line.** Forgetting the count
  line is the most common wrong answer here, because the move list
  itself is correct and the diff looks baffling.
- **The peg numbers are `1, 2, 3`, not `0, 1, 2`.** Off-by-one on peg
  labels produces a perfectly valid Hanoi solution for the wrong
  puzzle.
- **`hanoi(n, 1, 3, 2)` — mind the argument order.** Swapping `to` and
  `via` yields `2ⁿ − 1` legal moves that finish on peg 2. The signature
  `(d, from, to, via)` is worth writing as a comment before you fill
  in the body.
- **Do not `println` per move.** `65 535` calls is `65 535` flushes;
  one `StringBuilder` and one `print` is the difference between
  0.1 s and a timeout — trap #2 in `00-Java-Toolkit.md §4`.
- **`1 << n` at `n = 16` is `65 536`, comfortably inside `int`.** Past
  `n = 30` you would need `1L << n` — though the *output* is by then
  too large to print at all, which is the real answer there.
- **`n = 1` prints `1` then `1 3`.** The `d == 0` base case handles
  it; a base case at `d == 1` works too but needs its own emit.

## 8. Interview angle

- **What is probed:** whether you can state a recursion *and its
  lower-bound argument* in the same breath. Plenty of candidates recite
  the three phases; far fewer say "and the big disk must move at least
  once, which forces `T(n) ≥ 2T(n−1) + 1`, so this is optimal."
- **The follow-up:** "solve the recurrence." The `T(n) + 1 = 2(T(n−1)
  + 1)` substitution is the clean answer and it is the same technique
  that solves `T(n) = 2T(n/2) + n` by unrolling.
- **The second follow-up:** "four pegs instead of three." That is the
  Frame–Stewart problem, where the optimal count is only *conjectured*.
  Knowing the natural generalisation is open is a strong signal; "I
  would DP over the split point" is the practical answer.
- **Transfers to:** any divide-and-conquer where the combine step is
  `O(1)` and the recursion tree itself is the output — merge-sort
  traces, Sierpinski constructions, and the recursive enumeration
  style used in problem 16 (Apple Division).
