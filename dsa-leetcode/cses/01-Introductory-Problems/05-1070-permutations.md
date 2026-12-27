# 05. Permutations

> **CSES 1070** · [Task page](https://cses.fi/problemset/task/1070)
> **Difficulty** ★★☆☆☆ · **Pattern** Parity-split construction
> **LeetCode cousin** Distant Barcodes (LC 1054) — same "separate the
> things that clash by interleaving classes" idea
> **Harness** BufferedReader is fine — but the 10⁶-number output must
> go through one StringBuilder

---

## 1. The problem

A permutation of `1, 2, …, n` is *beautiful* if no two adjacent
elements differ by exactly `1`. Given `n`, print any beautiful
permutation, or `NO SOLUTION` if none exists.

**Input.** One line: the integer `n`.

**Output.** A beautiful permutation of `1 … n`, any valid one. If none
exists, print `NO SOLUTION`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Answers accepted | any valid one |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input          Input
5              3

Output         Output
4 2 5 3 1      NO SOLUTION
```

In `4 2 5 3 1` the adjacent gaps are `2, 3, 2, 2` — none equals `1`.
For `n = 3` no arrangement avoids putting `2` next to `1` or `3`.

---

## 2. What is really being asked

**This is a construction, not a search.** "Print any of them" is the
tell. You are not asked for the best, the lexicographically smallest,
or how many there are — so the expected answer is a rule that emits a
valid arrangement directly, in one pass, with no backtracking.

**Name the conflict graph.** Value `k` clashes only with `k − 1` and
`k + 1`. Every clash is between a number and its immediate
neighbours — which means every clash crosses parity. Two evens never
clash. Two odds never clash.

**That hands you the construction.** Put all the evens together, then
all the odds. Inside each block consecutive entries differ by `2`, so
the only place a violation can hide is the single seam where the last
even meets the first odd. One junction to check, not `n` of them.

**Only the tiny cases can fail.** Once `n ≥ 4` the seam is wide, and
`n = 1` is trivially fine. The interesting work is proving that
`n = 2` and `n = 3` are genuinely impossible rather than just hard —
otherwise you are guessing at a special case.

---

## 3. Brute force

**The honest first idea.** Backtrack: place values one at a time,
rejecting any placement that differs by `1` from the previous one, and
stop at the first complete arrangement. It is correct, it finds a
solution when one exists, and it proves impossibility when one does
not.

**Cost.** Time `O(n!)` in the worst case, space `O(n)` for the recursion
and the used-marks:

```
n = 10  ⇒ 10! = 3.6·10⁶      instant
n = 13  ⇒ 13! = 6.2·10⁹      already ~60 s
n = 10⁶ ⇒ 10⁶! — more than atoms in the universe
```

**Read it as:** factorial growth is usable to about `n = 12` and
meaningless past it, so backtracking can never be the submission for
`n ≤ 10⁶`.

- `n!` — the number of orderings of `n` distinct values

**But do not throw the brute force away.** Run it for `n = 1 … 10` on
your own machine and it tells you two things you would otherwise have
to guess: solutions exist for every `n` except `2` and `3`, and the
outputs it finds are already parity-clustered. Using an exponential
oracle to *discover* a linear rule is a legitimate move, and saying so
out loud in an interview reads as method rather than luck.

**Why `n = 2` and `n = 3` are impossible** — by hand, not by faith.
For `n = 2` both orderings put `1` next to `2`. For `n = 3` look at
where `2` sits: in the middle it touches both `1` and `3`; at either
end it touches whichever of `1`, `3` is placed beside it. Every seat
for `2` has a forbidden neighbour, so no arrangement survives.

---

## 4. Optimal approach

Emit every even number in increasing order, then every odd number in
increasing order.

```
 n = 8
   evens   2   4   6   8
   odds                    1   3   5   7
   output  2   4   6   8 │ 1   3   5   7
   gaps      2   2   2   7   2   2   2
                         ▲
                         └─ seam gap = 8 − 1 = 7  (never 1)
```

Small cases, checked by hand:

| `n` | Output | Seam gap | Valid |
|---|---|---|---|
| 1 | `1` | — | yes |
| 2 | `2 1` | `2−1 = 1` | **no** |
| 3 | `2 1 3` | `2−1 = 1` | **no** |
| 4 | `2 4 1 3` | `4−1 = 3` | yes |
| 5 | `2 4 1 3 5` | `4−1 = 3` | yes |

**The steps.**

1. If `n = 2` or `n = 3`, print `NO SOLUTION` and stop. Nothing else
   is impossible.
2. Append `2, 4, 6, …` up to `n`.
3. Append `1, 3, 5, …` up to `n`.
4. Print the buffer in one write.

**Why the seam is safe for `n ≥ 4`.** The last even printed is the
largest even `E ≤ n`, and the first odd printed is `1`, so the seam gap
is `E − 1`. For `n ≥ 4` we have `E ≥ 4`, hence `E − 1 ≥ 3 > 1`. The
only way the seam can be tight is `E = 2`, which happens exactly at
`n = 2` and `n = 3` — the two cases already excluded.

**Invariant.** Every adjacent pair inside a block differs by exactly
`2`, and the single cross-block pair differs by `E − 1 ≥ 3`, so no
adjacent difference equals `1` anywhere in the output.

**Warning — the mirror image is not symmetric.** Odds first then
evens breaks at `n = 4`: `1 3 2 4` has the adjacent pair `3, 2`. The
seam gap there is `L − 2` where `L` is the largest odd, which is `1`
when `L = 3`. Pick evens-first and the awkward case vanishes.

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

        if (n == 2 || n == 3) {         // the only impossible cases
            System.out.println("NO SOLUTION");
            return;
        }

        // 8 chars per number is enough for values up to 10^6
        StringBuilder sb = new StringBuilder(8 * n);
        for (int i = 2; i <= n; i += 2) sb.append(i).append(' ');
        for (int i = 1; i <= n; i += 2) sb.append(i).append(' ');
        sb.append('\n');

        System.out.print(sb);   // one write, not 10^6 of them
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Backtracking search | `O(n!)` | `O(n)` | Dead past `n ≈ 12` |
| `println` per value | `O(n)` | `O(1)` | TLE at `n = 10⁶` |
| Parity split | `O(n)` | `O(n)` output | **Accepted**, ~60 ms |

The `O(n)` space is the output buffer itself — about 16 MB of
characters at `n = 10⁶`, comfortably inside 512 MB.

---

## 7. Gotchas

- **`NO SOLUTION` is exact.** Uppercase, one space, no trailing
  punctuation. `No solution` or `NO_SOLUTION` is a wrong answer even
  though your reasoning was right.
- **`n = 1` is a solution, not an exception.** The output is `1`. Only
  `2` and `3` are impossible — an `if (n < 4)` guard fails test 1.
- **Never `println` inside the loop.** A million flushed writes is
  toolkit trap 2 and the most common TLE on this problem; build one
  `StringBuilder` and print it once.
- **Preallocate the builder.** Growing from the default 16 chars to
  8 MB reallocates and copies about twenty times. `new
  StringBuilder(8 * n)` removes that entirely.
- **Evens first, not odds first.** The odds-first mirror image is
  wrong at `n = 4`; the two orders are not interchangeable.
- **The checker accepts any valid answer**, so your output will not
  match the sample byte for byte — verify with a property check
  (is it a permutation, are all adjacent gaps ≠ 1), not a diff.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you look for structure in
  the conflict relation instead of searching. "Clashes only happen
  between consecutive integers, consecutive integers always have
  opposite parity, so the two parity classes are internally
  conflict-free" is the entire solution in one sentence — colour the
  graph, then concatenate the colour classes.
- **The follow-up they ask next.** "Prove `n = 2` and `n = 3` are the
  only impossible cases." Handle it constructively: exhibit the
  construction for `n ≥ 4`, then exhaust the two small cases by hand.
  Construction plus finite check is a complete proof, and it is
  shorter than any counting argument.
- **The generalisation.** "No two adjacent may differ by less than
  `k`." Same idea with `k` residue classes instead of `2`: emit the
  class of `0 mod k`, then `1 mod k`, and so on — but now every seam
  must be checked, not just one.
- **Where the pattern transfers.** LC 1054 (Distant Barcodes) and LC
  767 (Reorganize String) are the same "separate the clashing items
  by grouping into classes" move, with a heap instead of parity
  because the clash relation there is equality rather than adjacency.
