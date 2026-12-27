# 06. Multiplication Table

> **CSES 2422** · [Task page](https://cses.fi/problemset/task/2422)
> **Difficulty** ★★★☆☆ · **Pattern** Binary search on the answer
> **LeetCode cousin** Kth Smallest Number in Multiplication Table (668)
> **Harness** BufferedReader is fine

---

## 1. The problem

Build the `n × n` multiplication table — the cell in row `i`, column
`j` holds `i · j`. Write out all `n²` values, sort them, and print the
middle one. `n` is guaranteed odd, so "middle" is unambiguous.

**Input** — one integer `n`.

**Output** — one integer: the median of the table.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n < 10⁶`, always odd |
| Cell values | up to `n² ≈ 10¹²` |
| Cells | `n² ≈ 10¹²` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3            3
```

The `3 × 3` table holds `1 2 3 / 2 4 6 / 3 6 9`. Sorted that is
`1 2 2 3 3 4 6 6 9`; the 5th of 9 values is `3`.

---

## 2. What is really being asked

**Classify it first: this is a binary-search-on-the-answer problem.**
It has nothing to do with the grid, the geometry, or number theory. It
belongs with [02 — Sorting and Searching] — the same family as CSES
Factory Machines and Array Division, where you guess the answer and
ask a monotone yes/no question about the guess.

**The tell is the shape of the constraints.** `n < 10⁶` but the object
you are asked about has `n² ≈ 10¹²` elements. Whenever the *answer
space* is enormous and the *input* is small, you are being invited to
search the answer space, not to build the object.

**Turn "what is the median" into "how many are small".** Sorting needs
the whole multiset; counting does not. Define

```
count(x) = number of cells whose value is at most x
```

Then the median is the **smallest `x` with `count(x) ≥ (n²+1)/2`**.
That rephrasing is the entire solution, because `count` is cheap and
monotone.

**Why counting is cheap.** Row `i` is the arithmetic progression
`i, 2i, 3i, …, ni`. The number of its entries that are `≤ x` is
`⌊x / i⌋`, capped at `n` because the row is only `n` long. One
division per row, `n` rows.

---

## 3. Brute force

**The honest first idea.** Fill an array with all `n²` products, sort
it, and index the middle. This is exactly what the statement describes,
so it is the first thing to say out loud.

**Cost.** Time `O(n² log n)`, space `O(n²)`.

```
n ≈ 10⁶  ⇒  n² = 10¹² cells, 8 bytes each  ⇒  8 TB of RAM
Java's array length cap is 2³¹−1 ≈ 2·10⁹ ⇒ it cannot even be allocated
memory limit is 512 MB  ⇒  MLE before the clock starts
```

**Read it as:** this one dies on memory, not on time — the table is a
million times larger than the machine. Any solution must answer without
materialising the multiset.

- `n²` — the number of cells
- `log n` — the sort factor, irrelevant next to the space blow-up

**The two standard repairs, both still fatal.**

- **`k`-way merge with a heap.** The rows are individually sorted, so
  pop `k = (n²+1)/2 ≈ 5·10¹¹` times from an `n`-element min-heap. Time
  `O(k log n)`; the pop count alone is `5·10¹¹`, four thousand seconds.
- **Counting sort over the values.** Values reach `10¹²`, so the bucket
  array is `10¹²` entries. Same memory wall as before.

Both fail for the same reason: they still touch every cell. The
counting formula in §4 touches one cell per *row*.

---

## 4. Optimal approach

```
 n = 3          ×  │ 1  2  3
               ────┼──────────
                1  │ 1  2  3
                2  │ 2  4  6
                3  │ 3  6  9

 sorted:  1  2  2  3  3  4  6  6  9
                      ▲
                   position (9+1)/2 = 5   ⇒  answer 3
```

**Step 1 — count instead of sort.** For a guess `x`, count row by row:

```
cells ≤ x in row i  =  min( n, ⌊x / i⌋ )

count(x) = Σ over i = 1..n of  min( n, ⌊x / i⌋ )
```

**Read it as:** row `i` holds the multiples `i, 2i, …, ni`, so exactly
`⌊x/i⌋` of them are `≤ x` — unless that exceeds the row length `n`, in
which case the whole row qualifies.

- `⌊ ⌋` — floor, i.e. Java's integer division
- `Σ` — sum over the `n` rows

Worked at `x = 3, n = 3`:

```
 row 1:  1 2 3   ⌊3/1⌋ = 3, capped at 3   → 3
 row 2:  2 4 6   ⌊3/2⌋ = 1                → 1
 row 3:  3 6 9   ⌊3/3⌋ = 1                → 1
                                 count(3) = 5
```

And `count(2) = 2 + 1 + 0 = 3 < 5`, so `3` is the smallest guess that
reaches the median position. Matches the sample.

**Step 2 — `count` is non-decreasing in `x`.** Raising `x` can only add
cells, never remove them. So the predicate `count(x) ≥ k` is `false`
for a while and then `true` forever — the exact shape binary search
needs.

```
 x       1   2   3   4   5   6   7   8   9
 count   1   3   5   6   6   8   8   8   9
 ≥ 5 ?   N   N   Y   Y   Y   Y   Y   Y   Y
                 ▲ first true
```

**Read it as:** binary search on `x` over `[1, n²]` for the boundary
between `N` and `Y`. About `log₂(10¹²) ≈ 40` probes, each `O(n)`.

**Step 3 — the answer is automatically a real table value.** This is
the step people skip and then doubt. Let `x*` be the smallest `x` with
`count(x) ≥ k`. If `x*` did not appear in the table, then no cell holds
exactly `x*`, so `count(x*) = count(x* − 1) ≥ k` — contradicting
minimality. Hence `x*` is in the table, and it is the `k`-th smallest
value. **You never need to snap the result to a nearby product.**

**Invariant.** Throughout the search, `lo ≤ answer ≤ hi`, and every
`x < lo` has `count(x) < k` while every `x ≥ hi` has `count(x) ≥ k`.

**Sanity number.** At `n = 999 999` the answer is `186 682 420 008` —
about `0.187 · n²`, not `0.5 · n²`. The table is heavily skewed toward
small products because most cells sit near the low-`i`, low-`j` corner,
which is worth knowing before you "sanity check" against `n²/2`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static long n;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        n = Long.parseLong(br.readLine().trim());
        long k = (n * n + 1) / 2;   // 1-based median position
        long lo = 1, hi = n * n;    // n^2 ~ 10^12: long everywhere
        while (lo < hi) {
            long mid = lo + (hi - lo) / 2;
            if (count(mid) >= k) hi = mid;
            else lo = mid + 1;
        }
        System.out.println(lo);
    }

    // cells of the table holding a value <= x
    static long count(long x) {
        long c = 0;
        for (long i = 1; i <= n; i++) {
            c += Math.min(n, x / i);
        }
        return c;
    }
}
```

An easy constant-factor win, if you want it: every row with
`i ≤ x / n` contributes a full `n`, so start the loop at
`min(n, x/n) + 1` and add `min(n, x/n) · n` up front. It cuts roughly a
quarter of the divisions; the plain version already runs in ~50 ms.

---

## 6. Complexity

| Approach | Time | Space | Verdict at n ≈ 10⁶ |
|---|---|---|---|
| Build and sort | `O(n² log n)` | `O(n²)` | 8 TB, MLE |
| Heap `k`-way merge | `O(n² log n)` | `O(n)` | ~4000 s, TLE |
| Binary search + count | `O(n log n²)` | `O(1)` | ~50 ms, AC |

`log(n²) = 2 log n ≈ 40` probes times `10⁶` divisions is `4·10⁷`
operations — comfortably inside the budget table in
00-Java-Toolkit.md §5.

---

## 7. Gotchas

- **Everything is `long`.** `n * n` with `int n = 999999` overflows to
  a negative number, `k` goes negative, and the search returns `1`.
  The high bound, the midpoint, `k`, and the accumulator in `count`
  must all be `long` — trap 3 in 00-Java-Toolkit.md.
- **`mid = lo + (hi - lo) / 2`, not `(lo + hi) / 2`.** Both fit in a
  `long` here, but the subtraction form is the habit you want when the
  bounds do approach `2⁶³`.
- **Search for the *first* `true`, and keep `hi = mid`.** Writing
  `hi = mid - 1` skips the boundary and returns the value just below
  the median.
- **The median index is `(n²+1)/2`, not `n²/2`.** With `n` odd, `n²` is
  odd; `n²/2` in integer arithmetic lands one position early and
  returns a smaller table value on ties.
- **Do not round the result to the nearest product.** By the argument
  in §4 step 3 the binary search already lands on a table value; extra
  "snapping" code is how correct solutions get broken.
- **`n = 1` must print `1`.** The loop `lo = hi = 1` never executes and
  prints the right thing — check it anyway, it is the cheapest test.

---

## 8. Interview angle

- **The probe is "can you turn an order statistic into a count?"**
  Saying "the `k`-th smallest is the smallest `x` whose count of
  values `≤ x` reaches `k`" is the transferable sentence. It works for
  any implicit multiset you can count cheaply.
- **The follow-up is "prove the answer is in the table".** Interviewers
  ask this precisely because most candidates cannot, and then add a
  wrong snapping step. The one-line contradiction in §4 is the answer.
- **The second follow-up is "now `n` is even" or "give me the `k`-th,
  not the median".** Neither changes the algorithm: only `k` changes,
  and for an even-sized table you run the search twice and average.
- **Transfers to** LeetCode 668 (Kth Smallest Number in a
  Multiplication Table — the same problem), 378 (Kth Smallest in a
  Sorted Matrix), 719 (Kth Smallest Pair Distance) and 410 (Split Array
  Largest Sum) — the whole "binary search the answer, verify with a
  linear count" family.
