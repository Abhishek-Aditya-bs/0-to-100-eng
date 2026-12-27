# 07. Two Knights

> **CSES 1072** · [Task page](https://cses.fi/problemset/task/1072)
> **Difficulty** ★★☆☆☆ · **Pattern** Complementary counting, closed form
> **LeetCode cousin** none — pure CP; the transferable habit is
> "count everything, subtract the bad"
> **Harness** BufferedReader is fine

---

## 1. The problem

For every board size `k = 1, 2, …, n`, count the ways to place two
knights on a `k × k` chessboard so that they do **not** attack each
other. The knights are identical, so a placement is an unordered pair
of distinct squares.

**Input.** One line: the integer `n`.

**Output.** `n` integers, one per line — the answer for `k = 1 … n`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁴` |
| Board | `k × k`, two identical knights |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input     Output
8         0  6  28  96  252  550  1056  1848
          (one per line in the real output)
```

On a `1 × 1` board there is no way to place two pieces at all, so the
first answer is `0`. On `2 × 2` no knight move fits on the board, so
all `C(4,2) = 6` placements are safe.

---

## 2. What is really being asked

**This is a counting problem, not a chess problem.** You are asked
how many placements are safe, never which — so do not enumerate them.
With `n = 10⁴` boards to answer, the per-board work must be `O(1)`.

**Complementary counting is the whole idea.** Safe placements are hard
to describe directly, because "not attacking" depends on where both
knights sit relative to the edges. Attacking placements are easy: they
are exactly the knight moves that fit on the board. So compute

```
safe(k) = all pairs of squares − attacking pairs
```

**Read it as:** count every way to drop two pieces on the board, then
subtract the ways that happen to be a legal knight move apart.

**Both terms are closed forms.** The first is a binomial coefficient;
the second is a rectangle count, because a knight move is exactly the
long diagonal of a `2 × 3` box. That is section 4, and it is the part
worth remembering.

**The numbers are large.** At `k = 10⁴` the board has `10⁸` squares and
the pair count is about `5·10¹⁵`. Toolkit trap 3: `long` from the first
multiplication, not after it.

---

## 3. Brute force

**The honest first idea.** For each `k`, loop over all ordered pairs of
squares, test whether the two squares are a knight move apart, count
the ones that are not, and divide by two.

**Cost.** Time `O(k⁴)` per board, so summed over all boards:

```
one board k = 10⁴:  (k²)² = 10¹⁶ ordered pairs
all boards:         Σ k⁴ ≈ n⁵/5 = 2·10¹⁹
Java ≈ 10⁸ ops/s  ⇒  ~6·10¹¹ s  ⇒  ~20 000 years
```

**Read it as:** pairs of squares grow as the fourth power of the side,
so a single `10⁴`-board already needs ten quadrillion tests — and the
problem asks for ten thousand boards.

- `Σ k⁴ ≈ n⁵/5` — summing the fourth powers up to `n`

**The obvious improvement is still too slow.** Count attacking pairs
directly: for every square, try the `8` knight moves and keep the ones
that land on the board. That is `O(8k²)` per board, which is fine for
one board and fatal across all of them:

```
Σ 8k² for k = 1..10⁴  ≈ 8 · n³/3 ≈ 2.7·10¹²
Java ≈ 10⁸ ops/s  ⇒  ~7 hours  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `O(k²)` per board is `O(n³)` overall, still four
orders of magnitude past the budget — so the per-board work has to
drop to `O(1)`.

**And keep it anyway.** A `k ≤ 7` brute force is the only honest way to
check the formula you derive next. Write both; compare them.

---

## 4. Optimal approach

**Term 1 — all pairs.** A `k × k` board has `k²` squares and the two
knights are identical, so the number of unordered pairs is

```
C(k², 2) = k²·(k² − 1) / 2
```

**Read it as:** choose the first square `k²` ways and the second
`k² − 1` ways, then halve because swapping two identical knights is
the same placement.

- `C(m, 2)` — the count of unordered pairs drawn from `m` items

**Term 2 — attacking pairs.** A knight moves `(±1, ±2)` or `(±2, ±1)`.
Take any two squares that attack each other and draw the smallest
rectangle containing both: it is always `2 × 3` or `3 × 2`, never
anything else. So counting attacking pairs becomes counting boxes.

```
   a 2 × 3 box          the two attacking pairs inside it
   ┌───┬───┬───┐
   │ A │   │ B │        A ↔ D   (down 1, right 2)
   ├───┼───┼───┤        B ↔ C   (down 1, left  2)
   │ C │   │ D │
   └───┴───┴───┘        the middle column is never involved
```

Now count the boxes on a `k × k` board:

```
2 × 3 boxes : (k − 1) row positions × (k − 2) column positions
3 × 2 boxes : (k − 2) row positions × (k − 1) column positions
pairs       = 2 boxes-shapes × (k−1)(k−2) boxes × 2 pairs each
attack(k)   = 4·(k − 1)·(k − 2)
```

**Read it as:** a `2 × 3` box can start on any of `k − 1` rows and
`k − 2` columns, the `3 × 2` orientation gives the same count again,
and each box contributes exactly two attacking pairs.

- no pair is counted twice, because two squares a knight move apart
  have exactly one bounding box, and it is one of these two shapes

**Putting it together.**

```
safe(k) = k²·(k² − 1) / 2  −  4·(k − 1)·(k − 2)
```

**Check it by hand.**

| `k` | `C(k²,2)` | `4(k−1)(k−2)` | safe | expected |
|---|---|---|---|---|
| 1 | 0 | 0 | 0 | 0 |
| 2 | 6 | 0 | 6 | 6 |
| 3 | 36 | 8 | 28 | 28 |
| 4 | 120 | 24 | 96 | 96 |
| 8 | 2016 | 168 | 1848 | 1848 |

**Invariant / sanity.** The formula needs no special case for small
boards: at `k = 1` the factor `(k − 1)` is zero and at `k = 2` the
factor `(k − 2)` is zero, so `attack` vanishes exactly when no knight
move fits on the board.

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

        StringBuilder sb = new StringBuilder(20 * n);
        for (long k = 1; k <= n; k++) {       // k is long on purpose
            long cells = k * k;               // up to 1e8
            long all = cells * (cells - 1) / 2;   // up to 5e15
            long bad = 4 * (k - 1) * (k - 2);     // 0 for k = 1, 2
            sb.append(all - bad).append('\n');
        }

        System.out.print(sb);
    }
}
```

Declaring the loop variable as `long` is the whole overflow defence:
every product below is then computed in 64-bit from the start.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs per board | `O(n⁵)` | `O(1)` | TLE (~20 000 yr) |
| 8 moves per square | `O(n³)` | `O(1)` | TLE (~7 h) |
| Closed form | `O(n)` | `O(n)` output | **Accepted**, ~10 ms |

---

## 7. Gotchas

- **`long` before the first multiplication.** `k²·(k²−1)` reaches
  `10¹⁶`. Written with an `int k`, the product `k * k * (k * k - 1)`
  wraps as early as `k ≈ 256` and prints plausible-looking garbage
  for every larger board.
- **Divide after multiplying.** `k²·(k²−1)` is always even (one of two
  consecutive integers is), so the `/2` is exact — but only if you do
  it last. Halving `k²` first is wrong for odd `k`.
- **No special case for `k = 1, 2`.** The zero factors handle them.
  Adding an `if` is harmless but signals you did not check the
  formula's boundary behaviour.
- **The knights are identical.** If you count ordered pairs you get
  exactly twice the answer — `12` instead of `6` at `k = 2`, which the
  sample catches immediately.
- **`n` lines of output.** Build one `StringBuilder`; `println` in a
  `10⁴`-iteration loop is toolkit trap 2.
- **Check against brute force for `k ≤ 7`.** A wrong constant in the
  box count (2 instead of 4 is the usual slip) still matches the first
  two sample values and fails from `k = 3`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you flip to the complement
  without being told. "Safe" placements have messy edge behaviour;
  "attacking" placements are rigid little `2 × 3` boxes. Choosing
  which side of the complement to count is the single decision that
  makes this problem easy or impossible.
- **The follow-up they ask next.** "Two rooks." "Two bishops." Rooks
  are easy (`k²·(k²−1)/2 − k²·2(k−1)/2`); bishops force you to sum
  over diagonals of different lengths, which is a genuinely harder
  count and a good test of the same technique.
- **The generalisation.** On an `a × b` board the same box argument
  gives `2(a−1)(b−2) + 2(a−2)(b−1)` attacking pairs; three or more
  knights breaks the method, as inclusion-exclusion terms interact.
- **Where the habit transfers.** Complementary counting is standard in
  probability rounds ("at least one shared birthday"), in counting DP,
  and any time the forbidden configurations are more regular than the
  allowed ones.
