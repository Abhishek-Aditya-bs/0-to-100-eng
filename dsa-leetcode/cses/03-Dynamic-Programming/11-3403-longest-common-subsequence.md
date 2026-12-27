# 11. Longest Common Subsequence

> **CSES 3403** · [Task page](https://cses.fi/problemset/task/3403)
> **Difficulty** ★★★☆☆ · **Pattern** LCS grid DP + path recovery
> **LeetCode cousin** Longest Common Subsequence — LC 1143
> **Harness** BufferedReader is fine

## 1. The problem

Given two integer arrays, find their longest common subsequence — the
longest sequence obtainable from **both** arrays by deleting some
elements (possibly none) without reordering the rest. Print its length
and one such sequence.

**Input.** Line 1: `n` and `m`, the array sizes. Line 2: `n` integers,
the first array. Line 3: `m` integers, the second array.

**Output.** Line 1: the length of the LCS. Line 2: an example of such
a sequence. If several solutions exist, **any** of them is accepted.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 1000` |
| Values `aᵢ`, `bᵢ` | `1 ≤ v ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8 6
3 1 3 2 7 4 8 2
6 5 1 2 3 4

Output:
3
1 2 4
```

`1 2 4` sits inside `3 [1] 3 [2] 7 [4] 8 2` and inside
`6 5 [1] [2] 3 [4]`. The code in section 5 prints `1 3 4` — also
length 3, also valid; the judge accepts any optimum.

## 2. What is really being asked

**Subsequence, not substring.** Elements need not be adjacent; only
left-to-right order must survive. That one word separates this
`O(n·m)` DP from the sliding-window problem it gets confused with.

**It is edit distance with two operations.** Drop from `a`, drop from
`b`, or keep a matched pair. Same grid as problem 10, but the diagonal
is legal only on a match and the objective is **maximise** matched
pairs instead of minimising paid ones — one machine, opposite wiring.

**The extra demand is path recovery.** CSES wants the sequence itself,
which forbids problem 10's two-row trick: you keep the full
`1001 × 1001` table (~4 MB) and walk it backwards. Values reach `10⁹`,
so nothing is indexable by value — you only ever compare elements.

## 3. Brute force

**The honest first idea.** Enumerate every subsequence of `a`, and for
each one check whether it is also a subsequence of `b` with a greedy
two-pointer scan. Keep the longest that survives.

**Cost.** Time `O(2ⁿ · m)`, space `O(n)`.

```
n = 1000  ⇒  2¹⁰⁰⁰ subsequences of a
n = 30    ⇒  2³⁰ · 1000 ≈ 10¹² checks
Java does ~10⁸ simple ops/s  ⇒  ~3 hours at n = 30
                             ⇒  TLE (limit 1.00 s)
```

It is unusable past `n ≈ 22`. **A greedy is wrong, not merely slow:**
"match the earliest equal pair" on `a = [1,2,2]`, `b = [2,2,1]` takes
the `1` and returns 1, where the optimum is 2. The repair is the usual
one — there are only `10⁶` distinct prefix pairs, so memoise on them.

## 4. Optimal approach

**Two arrows and one gate.** A cell is filled from the left, the top,
or the diagonal — and the diagonal is open only on a match:

```
  ┌────────────┬────────────┐
  │ (i-1, j-1) │  (i-1, j)  │
  │ ↘ +1, only │ ↓ drop     │
  │  on a match│    a[i-1]  │
  ├────────────┼────────────┤
  │ (i, j-1)   │  ( i , j ) │
  │ → drop     │  ← filled  │
  │    b[j-1]  │            │
  └────────────┴────────────┘
```

### The DP, stated exactly

```
state      dp[i][j] = length of the LCS of a[0..i-1]
                      and b[0..j-1]

transition if a[i-1] == b[j-1]:
               dp[i][j] = dp[i-1][j-1] + 1
           else:
               dp[i][j] = max( dp[i-1][j], dp[i][j-1] )

base       dp[0][j] = 0   and   dp[i][0] = 0
           (an empty prefix shares nothing)

answer     dp[n][m]       bottom-right corner

order      i ascending outer, j ascending inner
```

**Read it as:** equal elements are always worth pairing up; otherwise
drop one element from either side and keep the better result.

- `dp[i-1][j-1] + 1` — the matched pair is consumed from both sides
- **Why matching is never a mistake:** any optimal LCS that avoids
  pairing `a[i-1]` with `b[j-1]` can have its last matched pair
  swapped for this one without getting shorter, so no `max` with the
  other branches is needed.

### Recovering the sequence

Walk backwards from `(n, m)` without any extra bookkeeping:

```
i = n, j = m
while i > 0 and j > 0:
    if a[i-1] == b[j-1]:  emit a[i-1]; i--; j--
    elif dp[i-1][j] >= dp[i][j-1]:  i--
    else:                           j--
reverse the emitted list
```

**Read it as:** replay the decision behind each cell, stepping to the
neighbour that justifies its value.

- the `>=` tie-break is arbitrary — any consistent rule yields *some*
  optimal sequence, which is all the judge asks for
- the walk is `O(n + m)`: each step drops a row, a column, or both

**Invariant.** `dp[i][j]` is final when written — all three sources
precede it in row-major order. During the walk, `dp[i][j]` always
equals the number of elements still to emit.

### The table for the sample

Rows are `a = 3 1 3 2 7 4 8 2`, columns are `b = 6 5 1 2 3 4`:

```
        ""  6  5  1  2  3  4
    ""   0  0  0  0  0  0  0
     3   0  0  0  0  0  1  1
     1   0  0  0  1  1  1  1
     3   0  0  0  1  1  2  2
     2   0  0  0  1  2  2  2
     7   0  0  0  1  2  2  2
     4   0  0  0  1  2  2  3
     8   0  0  0  1  2  2  3
     2   0  0  0  1  2  2 [3]  ← answer
```

The walk from `[3]` goes up twice (rows `2`, `8` contribute nothing),
takes the `4`, drifts up to the `3` in row 3, then left to the `1` in
row 2 — emitting `4, 3, 1`, reversed to `1 3 4`.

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
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());
        int[] a = new int[n], b = new int[m];
        st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++)
            a[i] = Integer.parseInt(st.nextToken());
        st = new StringTokenizer(br.readLine());
        for (int j = 0; j < m; j++)
            b[j] = Integer.parseInt(st.nextToken());

        // ~4 MB — the full table is needed for the walk
        int[][] dp = new int[n + 1][m + 1];
        for (int i = 1; i <= n; i++) {
            int[] row = dp[i], up = dp[i - 1];
            int ai = a[i - 1];
            for (int j = 1; j <= m; j++) {
                if (ai == b[j - 1]) {
                    row[j] = up[j - 1] + 1;
                } else {
                    row[j] = Math.max(up[j], row[j - 1]);
                }
            }
        }

        int len = dp[n][m];
        int[] out = new int[len];
        int k = len, i = n, j = m;
        while (i > 0 && j > 0) {          // replay the decisions
            if (a[i - 1] == b[j - 1]) {
                out[--k] = a[i - 1];
                i--; j--;
            } else if (dp[i - 1][j] >= dp[i][j - 1]) {
                i--;
            } else {
                j--;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(len).append('\n');
        for (int p = 0; p < len; p++) {
            if (p > 0) sb.append(' ');
            sb.append(out[p]);
        }
        sb.append('\n');
        System.out.print(sb);             // one flush, two lines
    }
}
```

`out` is filled from the back (`out[--k]`), so nothing is reversed.
Caching `dp[i]` and `dp[i-1]` in locals saves a bounds check per cell.

## 6. Complexity

| Approach | Time | Space | Verdict at n = m = 1000 |
|---|---|---|---|
| Enumerate subsequences | `O(2ⁿ·m)` | `O(n)` | Dies past n ≈ 22 |
| Grid DP + walk | `O(n·m)` | `O(n·m)` | Accepted, 10⁶ cells |
| Hirschberg | `O(n·m)` | `O(min(n,m))` | Same speed, 4 kB |

Hirschberg's divide-and-conquer recovers the path in linear memory —
the answer once `n, m` reach `10⁵` and the table stops fitting.

## 7. Gotchas

- **Your output will differ from the sample and still be correct.**
  Ties in the walk pick a different-but-equal optimum (`1 3 4` versus
  `1 2 4`). Never "fix" this by forcing the sample's answer.
- **Do not use rolling rows here.** Two rows give the length but
  destroy the path; the reconstruction needs the whole table. This is
  the one place where problem 10's memory trick is wrong.
- **Step only to a neighbour that justifies the cell.** Any consistent
  tie-break works, but a wrong step emits fewer than `len` values and
  leaves a `0` sitting in `out`, which prints as a stray `0`.
- **LCS is not longest common substring.** The substring recurrence
  resets to **`0`** on a mismatch and its answer is the table maximum,
  not the corner.
- **Length `0` is legal** when the arrays share nothing. Print `0` and
  then an empty line; do not skip the second line.

## 8. Interview angle

- **What is probed:** the reconstruction. The length is a memorised
  warm-up; walking the table back without parent pointers is what
  shows you understand what the cells mean.
- **The follow-up:** "do it in `O(min(n, m))` memory." That is
  Hirschberg: split `a` in half, compute one forward and one backward
  LCS row, find the column where they sum to the maximum, recurse on
  the two halves. Same `O(n·m)` time.
- **The second follow-up:** "the arrays are permutations." LCS then
  becomes LIS — map each value of `a` to its index in `b` and run
  patience sorting in `O(n log n)`.
- **Transfers to:** LC 1143 (LCS), LC 1035 (Uncrossed Lines — LCS with
  the story removed), LC 583 (Delete Operation for Two Strings).
