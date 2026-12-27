# 10. Edit Distance

> **CSES 1639** · [Task page](https://cses.fi/problemset/task/1639)
> **Difficulty** ★★★☆☆ · **Pattern** Levenshtein grid DP
> **LeetCode cousin** Edit Distance — LC 72
> **Harness** BufferedReader is fine

## 1. The problem

Given two strings, compute their **edit distance**: the minimum number
of operations that turn the first into the second. One operation is
adding a character, removing a character, or replacing a character —
each costs `1`, anywhere in the string.

**Input.** Line 1: a string of `n` characters. Line 2: a string of `m`
characters. Both use uppercase `A`–`Z`.

**Output.** One integer — the minimum edit distance.

| Quantity | Bound |
|---|---|
| `n` (first string) | `1 ≤ n ≤ 5000` |
| `m` (second string) | `1 ≤ m ≤ 5000` |
| Alphabet | `A`–`Z` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
LOVE
MOVIE

Output:
2
```

`LOVE → MOVE` replaces `L` with `M`, then `MOVE → MOVIE` inserts `I`.
Two operations, and no single operation can do it.

## 2. What is really being asked

**This is the definition of Levenshtein distance,** stated without the
name. There is no costume to strip off; the whole task is to recognise
the classic and get the grid right. The variant is the plain one: unit
costs, all three operations allowed, **minimise** (not count).

**The one idea that makes it a DP.** Look at the *last* character of
each string. Whatever the cheapest edit script is, its final act on
those two positions is one of exactly four things: they already match
and nothing happens, or the script replaced, or it deleted from the
first string, or it inserted into the first string. Each case leaves a
strictly smaller pair of prefixes behind.

**That prefix pair is the state.** `(i, j)` = "I have already dealt
with the first `i` characters of `a` and the first `j` of `b`." There
are `(n + 1)(m + 1) ≤ 25·10⁶` such pairs, and each is answered from
three neighbours in `O(1)`.

**Read the grid as a path.** Cell `(i, j)` is a lattice point and the
moves are ↓ delete, → insert, ↘ replace-or-match; the answer is the
cheapest path from top-left to bottom-right, diagonals free on a match.

## 3. Brute force

**The honest first idea.** Recurse on the four cases directly, no
table:

```
f(i, j):
  if i == 0: return j          // insert j chars
  if j == 0: return i          // delete i chars
  if a[i] == b[j]: return f(i-1, j-1)
  return 1 + min(f(i-1, j-1),  // replace
                 f(i-1, j),    // delete
                 f(i, j-1))    // insert
```

**Cost.** Time `O(3^(n+m))`, space `O(n + m)` for the stack.

```
n = m = 5000  ⇒  branching 3 per level, depth up to 10⁴
              ⇒  ~3¹⁰⁰⁰⁰ calls
Java does ~10⁸ simple ops/s  ⇒  heat death of the universe
even n = m = 15 ⇒ ~3³⁰ ≈ 2·10¹⁴  ⇒  TLE (limit 1.00 s)
```

**Why it is redundant.** `f(3, 4)` is reached by delete-then-insert,
by insert-then-delete, and by countless longer detours. There are only
`25·10⁶` distinct `(i, j)` pairs, so memoising collapses `3^(n+m)`
into `n·m`. That is the entire optimisation.

## 4. Optimal approach

**The three arrows into a cell.** Every cell is filled from its left,
its top, and its diagonal neighbour — never from anything further away:

```
        b[j-1]
          │
   ┌──────┴──────┬─────────────┐
   │  (i-1,j-1)  │   (i-1,j)   │
   │   ↘ replace │    ↓ delete │
   ├─────────────┼─────────────┤
   │   (i,j-1)   │   ( i , j ) │
   │   → insert  │   ← filled  │
   └─────────────┴─────────────┘

   ↘ costs 0 when a[i-1] == b[j-1], else 1
   ↓ and → always cost 1
```

### The DP, stated exactly

```
state      dp[i][j] = edit distance between a[0..i-1]
                      and b[0..j-1]   (prefixes of length i, j)

transition if a[i-1] == b[j-1]:
               dp[i][j] = dp[i-1][j-1]
           else:
               dp[i][j] = 1 + min( dp[i-1][j-1],   replace
                                   dp[i-1][j],     delete
                                   dp[i][j-1] )    insert

base       dp[0][j] = j        (insert j characters)
           dp[i][0] = i        (delete i characters)

answer     dp[n][m]            bottom-right corner

order      i ascending outer, j ascending inner
           (every source cell is already final)
```

**Read it as:** matching characters are free and shrink both prefixes;
otherwise pay `1` and shrink whichever prefix the chosen operation
consumes.

- `a[i-1]` — the `i`-th character of `a`, since the array is 0-based
  while the DP index counts *lengths*
- `min` over three, not four — a match is never worse than paying, so
  the two branches never need to be combined

**The steps.**

1. Fill row `0` with `0, 1, 2, …, m` — turning the empty string into
   `b[0..j-1]` needs `j` insertions.
2. For each `i`, set `dp[i][0] = i` — deleting all of `a`'s prefix.
3. Sweep `j` left to right, applying the transition.
4. Read `dp[n][m]`.

**Invariant.** When cell `(i, j)` is written it is already the true
optimum for that prefix pair, because all three of its sources lie
strictly earlier in the row-major order.

### The table for the sample

`a = LOVE` down the rows, `b = MOVIE` across the columns:

```
        ""   M    O    V    I    E
    ""   0    1    2    3    4    5
    L    1    1    2    3    4    5
    O    2    2    1    2    3    4
    V    3    3    2    1    2    3
    E    4    4    3    2    2   [2]  ← answer
```

Trace it back: `(4,5)` is free from `(3,4)` (`E == E`); `(3,4)` pays 1
over `(3,3)` — the inserted `I`; free diagonals run down to `(1,1)`,
which pays 1 over `(0,0)` — the `L → M` replace. Two paid steps.

**Memory.** A full `5001 × 5001` `int[][]` is ~100 MB. Row `i` reads
only row `i-1` and itself, so keep **two rows** and swap them: `O(m)`,
about 40 kB, and far friendlier to cache.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        char[] a = br.readLine().trim().toCharArray();
        char[] b = br.readLine().trim().toCharArray();
        int n = a.length, m = b.length;

        int[] prev = new int[m + 1];
        int[] cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;   // row 0

        for (int i = 1; i <= n; i++) {
            cur[0] = i;                    // delete the whole prefix
            char ai = a[i - 1];
            for (int j = 1; j <= m; j++) {
                if (ai == b[j - 1]) {
                    cur[j] = prev[j - 1];          // free diagonal
                } else {
                    int best = prev[j - 1];        // replace
                    if (prev[j] < best) best = prev[j];
                    if (cur[j - 1] < best) best = cur[j - 1];
                    cur[j] = best + 1;
                }
            }
            int[] t = prev; prev = cur; cur = t;   // swap the rows
        }
        System.out.println(prev[m]);       // prev holds row n
    }
}
```

`prev` and `cur` are swapped, never copied — `O(1)` per row.

## 6. Complexity

| Approach | Time | Space | Verdict at n = m = 5000 |
|---|---|---|---|
| Naive recursion | `O(3^(n+m))` | `O(n+m)` | Dies past n ≈ 15 |
| Full table DP | `O(n·m)` | `O(n·m)` | Passes, ~100 MB |
| Two rolling rows | `O(n·m)` | `O(m)` | Accepted, ~40 kB |

`n·m = 25·10⁶` cells with a few operations each is well inside the
`10⁸` ops/s budget from 00-Java-Toolkit.md §5.

## 7. Gotchas

- **Index confusion is the bug that will bite you.** `dp` indices are
  *lengths*; the character at DP index `i` is `a[i - 1]`. Mixing the
  two silently shifts the whole table by one.
- **Both base rows are mandatory.** Forgetting `dp[i][0] = i` leaves
  zeros there and the answer comes out too small — and the sample
  still passes, because `LOVE`/`MOVIE` never uses a long deletion run.
- **Swap the row arrays, do not `clone()` them.** `prev = cur.clone()`
  inside the outer loop adds `5000 × 5000` copies of work and an
  allocation per row; it is the difference between 0.2 s and a TLE.
- **`cur[j-1]` must be the *current* row** (the insert case) while
  `prev[j]` is the previous one (the delete case). Reading both from
  `prev` is a classic and gives answers that are too large.
- **`trim()` the input lines.** A stray `\r` becomes a real character
  and adds 1 to the distance.

## 8. Interview angle

- **What is probed:** whether you can define the state out loud before
  writing code. "dp[i][j] is the distance between the first i of a and
  the first j of b" — say that sentence first and the transition falls
  out; start coding first and you will fight the indices.
- **The follow-up:** "reconstruct the actual edit script." Keep the
  full table (or re-run in blocks), then walk backwards from `(n, m)`
  choosing the neighbour that justifies the value — `O(n + m)` steps.
- **The second follow-up:** "different costs per operation", or "only
  insert and delete are allowed". Unit costs become weights in the
  same transition; dropping replace turns the problem into
  `n + m − 2·LCS(a, b)`.
- **Transfers to:** LC 72 (Edit Distance), LC 583 (Delete Operation for
  Two Strings), LC 1143 (LCS) — one grid, three arrows, different
  costs on the diagonal.
