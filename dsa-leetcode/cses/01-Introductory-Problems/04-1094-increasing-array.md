# 04. Increasing Array

> **CSES 1094** · [Task page](https://cses.fi/problemset/task/1094)
> **Difficulty** ★★☆☆☆ · **Pattern** Greedy prefix-maximum sweep
> **LeetCode cousin** Minimum Increment to Make Array Unique (LC 945)
> — same "only increases allowed, minimise the total" shape
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given an array of `n` integers. You want it to be *increasing*
— every element at least as large as the one before it. One move
increases any single element by one. Report the minimum number of
moves.

**Input.** First line: `n`. Second line: `n` integers `x₁ … xₙ`.

**Output.** One integer — the minimum number of moves.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
3 2 5 1 7

Output
5
```

`3` stays; `2` must reach `3`, costing `1`; `5` is already fine; `1`
must reach `5`, costing `4`; `7` is fine. Total `1 + 4 = 5`.

---

## 2. What is really being asked

**"Increasing" here means non-decreasing.** Equal neighbours are
legal — the statement says *at least as large*. Reading it as
*strictly* increasing changes every answer and is the single most
common wrong submission on this problem.

**You can only push values up, never down.** That one-sidedness is the
whole game. It means the first element can never change (nothing
before it forces it up and lowering is illegal), and it means every
later element is squeezed from below by everything that came before.

**So each position has a forced floor: the maximum of the prefix.**
Formally, if the final array `b` is non-decreasing and `bᵢ ≥ aᵢ` for
all `i`, then by induction `bᵢ ≥ max(a₀ … aᵢ)`. Every element must
pay at least the gap up to its prefix maximum, and paying exactly that
already produces a non-decreasing array. Lower bound met — greedy is
optimal, with a real proof rather than a hunch.

**The arithmetic is the other half.** Up to `2·10⁵` elements each
lifted by up to `10⁹` is `2·10¹⁴` moves. Toolkit trap 3: the answer is
a `long`, even though every array value fits in an `int`.

---

## 3. Brute force

**The honest first idea is the statement, executed literally.** "While
the array is not sorted, find a place where `a[i] < a[i-1]` and add
one to `a[i]`. Count the additions." It is obviously correct — it is
the definition of a move — and it is hopeless.

**Cost.** Time `O(total moves)`, which is the *answer itself*, not a
function of `n`:

```
worst input: a = [10⁹, 1, 1, …, 1]   with n = 2·10⁵
moves       ≈ 2·10⁵ × 10⁹ = 2·10¹⁴
Java        ≈ 10⁸ simple ops/s  ⇒  ~2·10⁶ s  ⇒  ~23 days
```

**Read it as:** one adversarial array makes the move count two hundred
trillion, so simulating moves one at a time needs weeks against a
one-second limit.

- the array here is a huge value followed by the smallest legal ones,
  which is exactly the input the setters include

**The second bad idea: search over final arrays.** Some readers reach
for DP over "the value I settle position `i` at". The value range is
`10⁹`, so the state space is `n × 10⁹` — you cannot even allocate the
table, let alone fill it. Both failures point the same way: never
enumerate moves or values, compute the gap in closed form.

---

## 4. Optimal approach

Sweep left to right carrying the running maximum. That running maximum
*is* the final value of the current position.

```
 index     0     1     2     3     4
 a         3     2     5     1     7
 run max   3     3     5     5     7   ← the array you end up with
           │     │     │     │     │
 pay       0    +1     0    +4     0   ⇒ total 5
                 ▲           ▲
                 └───────────┴── each pays run − a[i], never less
```

**The steps.**

1. Read `a₀`. Set `run = a₀` and `moves = 0`. The first element is
   free — nothing can force it up.
2. For each later element `x`: if `x < run`, add `run − x` to `moves`
   (the element is lifted to `run` and stays there). Otherwise set
   `run = x`.
3. Both branches collapse to: `if (x > run) run = x; else moves +=
   run - x;`.
4. Print `moves` as a `long`.

**Invariant.** After processing index `i`, `run = max(a₀ … aᵢ)`, which
is the value position `i` must hold in any optimal final array, and
`moves` is the minimum cost to make the prefix `a₀ … aᵢ`
non-decreasing.

**Why greedy cannot be beaten here.** The cost of each position is
bounded below by its prefix maximum, independently of every choice you
make elsewhere. Summing independent lower bounds gives a lower bound
for the whole array, and the sweep attains it — so no cleverer
schedule exists. That argument, not the code, is what you say in an
interview.

---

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

        StringTokenizer st = new StringTokenizer(br.readLine());
        long moves = 0;
        int run = Integer.parseInt(st.nextToken());  // a[0] is free

        for (int i = 1; i < n; i++) {
            int x = Integer.parseInt(st.nextToken());
            if (x > run) {
                run = x;            // new prefix maximum
            } else {
                moves += run - x;   // lift x up to the floor
            }
        }

        System.out.println(moves);  // up to 2e14: must be long
    }
}
```

No array is stored: the sweep needs one element at a time, so memory
is `O(1)` beyond the input buffer.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Simulate single moves | `O(answer)` | `O(1)` | TLE (~23 days) |
| DP over final values | `O(n · 10⁹)` | huge | Cannot allocate |
| Prefix-max sweep | `O(n)` | `O(1)` | **Accepted**, ~5 ms |

---

## 7. Gotchas

- **The answer needs `long`.** `2·10⁵` elements × `10⁹` lift =
  `2·10¹⁴`, about `10⁵` times `Integer.MAX_VALUE`. Each individual
  gap fits in an `int`; the running total does not.
- **Non-decreasing, not strictly increasing.** Equal adjacent values
  cost nothing. Adding `+1` per position "to keep it increasing"
  overcounts on every test with duplicates.
- **You may not decrease anything.** If lowering were allowed the
  answer would change completely (that is a slope-trick problem, not
  a sweep) — re-read the move definition before optimising.
- **`n = 1` is legal** and the answer is `0`. A loop that starts at
  index `1` handles it; one that reads a second token does not.
- **Do not sort.** Sorting produces a non-decreasing array, but not
  the one you are allowed to reach — you can only raise elements in
  place, never move them.
- **`Scanner` on `2·10⁵` tokens** is toolkit trap 1; keep the
  `BufferedReader` plus `StringTokenizer` pair.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you *prove* the greedy or
  merely assert it. The two-line argument — "every element is bounded
  below by its prefix maximum, and taking that bound everywhere is
  already feasible" — is a complete optimality proof, and stating it
  unprompted separates a senior answer from a pattern-matched one.
- **The follow-up they ask next.** "Now make it *strictly*
  increasing." Substitute `cᵢ = aᵢ − i` and run the identical sweep:
  `b` is strictly increasing exactly when `bᵢ − i` is non-decreasing.
  Reindexing to reuse a solved problem is a reusable trick.
- **The harder follow-up.** "Now you may also *decrease* elements, at
  cost 1 per unit." That is isotonic regression under L1 and needs
  slope trick with a max-heap — `O(n log n)`. Knowing the name and
  that it is strictly harder is enough at this stage.
- **Where the pattern transfers.** LC 945, LC 665, and every
  "running max / running min carried across one sweep" problem —
  including the stock-profit family, which is the same sweep with the
  comparison flipped.
