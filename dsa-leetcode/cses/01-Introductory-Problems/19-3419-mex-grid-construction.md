# 19. Mex Grid Construction

> **CSES 3419** · [Task page](https://cses.fi/problemset/task/3419)
> **Difficulty** ★★☆☆☆ · **Pattern** Mex table is the XOR (Nim) table
> **LeetCode cousin** none — pure CP (nearest: Nim Game, 292)
> **Harness** BufferedReader is fine

---

## 1. The problem

Fill an `n×n` grid row by row, left to right. Each cell gets the
**smallest non-negative integer that does not already appear** either
to its left in the same row or above it in the same column. Print the
finished grid.

The cell at the top-left sees nothing, so it gets `0`. Everything else
follows mechanically from the cells already written.

**Input** — one line with the integer `n`.

**Output** — `n` lines of `n` integers, the completed grid.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| Cell values | `0 … 127` (see §4) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5            0 1 2 3 4
             1 0 3 2 5
             2 3 0 1 6
             3 2 1 0 7
             4 5 6 7 0
```

Take the cell at row 1, column 2 (0-indexed), which holds `3`. To its
left the row already has `{1, 0}`; above it the column already has
`{2}`. The union is `{0, 1, 2}`, so the smallest missing non-negative
integer is `3`.

---

## 2. What is really being asked

**The operation has a name: mex.** "Minimum excludant" of a set is the
smallest non-negative integer not in it. It is the central operation
of combinatorial game theory — the Sprague-Grundy value of a position
is the mex of the Grundy values of its options.

**And this exact table has a name too: it is the XOR table.** The
answer at row `i`, column `j` is `i ⊕ j`, bitwise exclusive-or. That
identity is why this problem exists; the grid is the addition table of
**Nim**, where the Grundy value of a two-pile position `(i, j)` is
`i ⊕ j`.

**So there are two honest readings of the task.** With `n ≤ 100` you
can simulate the definition directly and be done in milliseconds. Or
you can recognise the table and print `i ^ j`. The simulation gets the
green tick; the identity is the only part that transfers to anything
else, so §4 spends its whole budget proving it.

**Read the constraint as a hint, not a licence.** `n ≤ 100` is small
precisely so that the problem can be solved without the insight —
CSES is showing you the table and inviting you to notice what it is.

---

## 3. Brute force

**The honest first idea.** Do exactly what the statement says. Keep
the grid in an `int[n][n]`. For each cell, mark the values already
present in its row-prefix and column-prefix in a small boolean array,
then scan upward from `0` for the first unmarked value.

**Cost.** Time `O(n³)`, space `O(n²)`.

```
n = 100  ⇒  n² = 10⁴ cells
each cell marks ≤ 2n = 200 neighbours, then probes ≤ 2n values
⇒ ~4 × 10⁶ primitive operations
Java does ~10⁸ simple ops/s ⇒ ~0.04 s ⇒ AC, 25× under the limit
```

**Read it as:** the direct simulation is not close to the time limit,
so **brute force IS the intended solution here** — say that out loud
rather than inventing a bottleneck that does not exist.

- `n³` — `n²` cells times an `O(n)` mex scan per cell

**The naive-but-worse variant, for contrast.** Build a
`HashSet<Integer>` per cell and probe it with `contains`:

```
same ~4 × 10⁶ steps, but every one boxes an int
Java does ~10⁷ boxed ops/s  ⇒  ~0.4 s
```

**Read it as:** identical asymptotics, ten times the wall-clock, and
ten times closer to a TLE — for no benefit. This is trap 6 from
00-Java-Toolkit.md: when the key range is known and small, a
`boolean[]` beats a `HashSet` every time.

**Where the simulation genuinely dies.** It needs the whole grid in
memory and `O(n)` work per cell. Ask for a single cell of a
`10⁹ × 10⁹` grid and it is finished; the closed form answers in one
instruction. That is the reason to find the closed form.

---

## 4. Optimal approach

Write the `4×4` corner of the table in decimal and in binary:

```
        j =  0     1     2     3
      ┌─────┬─────┬─────┬─────┐
i = 0 │  0  │  1  │  2  │  3  │      00 01 10 11
      ├─────┼─────┼─────┼─────┤
i = 1 │  1  │  0  │  3  │  2  │      01 00 11 10
      ├─────┼─────┼─────┼─────┤
i = 2 │  2  │  3  │  0  │  1  │      10 11 00 01
      ├─────┼─────┼─────┼─────┤
i = 3 │  3  │  2  │  1  │  0  │      11 10 01 00
      └─────┴─────┴─────┴─────┘

     cell(i, j) = i ⊕ j        ⊕ = bitwise XOR
```

**Read it as:** each cell is the bitwise exclusive-or of its row and
column index — add the two indices in binary, column by column, with
no carry.

- `⊕` — XOR: `1` where the two bits differ, `0` where they agree
- `mex(S)` — the smallest integer `≥ 0` not in the set `S`

**The proof, in two halves.** Fix `(i, j)` and let `k = i ⊕ j`. To
show `mex = k` we show `k` is absent and every `v < k` is present.

**Half 1 — `k` is not already used.** A cell to the left holds
`i ⊕ j'` for some `j' < j`. If `i ⊕ j' = i ⊕ j`, XOR both sides by `i`
to get `j' = j`, a contradiction. Same argument down the column.

**Half 2 — every `v < k` is already used.** Let `d` be the highest bit
where `v` and `k` differ. Because `v < k`, bit `d` of `k` is `1` and
of `v` is `0`; since `k = i ⊕ j` has bit `d` set, **exactly one** of
`i`, `j` has it.

```
 case A:  bit d of j is 1, bit d of i is 0
          put  j' = v ⊕ i    ⇒   i ⊕ j' = v

          bits above d:  v and k agree, so j' and j agree
          bit d:         j has 1,  j' has 0
          ⇒ j' < j, and cell (i, j') already holds v
```

**Read it as:** flipping `k` down to `v` at its top differing bit
flips the corresponding index strictly downward, so `v` is guaranteed
to sit earlier in the same row. Case B mirrors it: if bit `d` of `i`
is `1`, then `i' = v ⊕ j < i` and `v` sits above in the same column.

So every `v < k` is present and `k` is not — the mex is exactly `k`.

**Invariant.** After filling the grid in row-major order, every
written cell `(r, c)` holds `r ⊕ c`, and each row and column so far
contains distinct values.

**Corollary on the value range.** With `n ≤ 100` both indices are
`< 128`, so `i ⊕ j < 128`: every cell fits in three characters and the
whole output is under 40 kB.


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
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (j > 0) sb.append(' ');
                sb.append(i ^ j);          // mex table = XOR table
            }
            sb.append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }
}
```

If you would rather submit the literal definition, this is the honest
simulation — same output, `O(n³)`:

```java
int[][] g = new int[n][n];
boolean[] seen = new boolean[2 * n + 2];
for (int i = 0; i < n; i++) {
    for (int j = 0; j < n; j++) {
        java.util.Arrays.fill(seen, false);
        for (int c = 0; c < j; c++) seen[g[i][c]] = true;
        for (int r = 0; r < i; r++) seen[g[r][j]] = true;
        int v = 0;
        while (seen[v]) v++;
        g[i][j] = v;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 100 |
|---|---|---|---|
| `HashSet` mex | `O(n³)` boxed | `O(n²)` | ~0.4 s, AC but tight |
| `boolean[]` mex | `O(n³)` | `O(n²)` | ~0.04 s, comfortable |
| `i ^ j` | `O(n²)` | `O(1)` | output-bound, instant |

The XOR form is `O(1)` per cell, so it also answers "what is cell
`(10⁹, 10⁹)`?" — the only version of this question that the
simulation cannot touch.

---

## 7. Gotchas

- **The `seen` array must be sized for the *values*, not the
  indices.** A mex over `2n` earlier entries can be as large as `2n`,
  so `new boolean[2*n + 2]` is the safe size. Sizing it `n` gives an
  `ArrayIndexOutOfBoundsException` on the first row of a large `n`.
- **`Arrays.fill(seen, false)` inside the double loop is what makes
  the naive version `O(n³)` rather than `O(n⁴)`** — do not reallocate
  a fresh array per cell.
- **`^` in Java is XOR, not exponentiation.** Coming from Python or a
  maths background this reads wrong; `i ^ j` here is deliberate.
- **`n = 1` must print a single `0` and a newline.** Guard your
  separator logic so it does not emit a leading or trailing space on a
  one-column grid.
- **Print once.** `n² = 10⁴` values is small, but the habit of one
  `StringBuilder` and one flush is the habit that saves the `n = 1000`
  problems later — see trap 2 in 00-Java-Toolkit.md.

---

## 8. Interview angle

- **The probe is pattern recognition under pressure.** An interviewer
  who sets this wants to see you compute the `4×4` corner by hand,
  stare at `0 1 2 3 / 1 0 3 2`, and say "that is XOR". The habit is
  *always write the small table first* — you cannot recognise a
  pattern you have not printed.
- **The follow-up is "prove it".** Have the two halves ready: `k` is
  absent by cancellation, and every `v < k` is present by flipping the
  top differing bit. That argument is three sentences and it is
  exactly the argument used for Nim.
- **The real follow-up is Nim itself.** "Two piles of `i` and `j`
  stones, players alternate removing any number from one pile, last
  move wins — who wins?" The answer is this grid: the losing positions
  are the zeros, `i ⊕ j = 0`, i.e. `i = j`. Then they generalise to
  `k` piles and you say Sprague-Grundy.
- **Transfers to** LeetCode 292 (Nim Game), 1908 (Game of Nim), and
  the whole "XOR of a range" family — every one of them rests on
  `x ⊕ x = 0` and on XOR being its own inverse.
