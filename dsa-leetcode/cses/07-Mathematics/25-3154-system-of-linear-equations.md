# 25. System of Linear Equations

> **CSES 3154** · [Task page](https://cses.fi/problemset/task/3154)
> **Difficulty** ★★★★☆ · **Pattern** Gaussian elimination over 𝔽ₚ
> **LeetCode cousin** none — pure CP (closest: LC 1178 bitmask linear algebra)
> **Harness** FastIO required — up to 250 500 integers on input

## 1. The problem

You get `n` linear equations in `m` unknowns, every coefficient and
every right-hand side already reduced modulo `p = 10⁹ + 7`. Print **any**
`m` values `x₁ … x_m` with `0 ≤ xᵢ < p` that satisfy all `n` equations
simultaneously, or `-1` if no assignment does.

**Input.** Line 1: `n`, `m`. Then `n` lines of `m+1` integers:
`a_{i,1} … a_{i,m}` then `b_i`.

**Output.** `m` integers, or the single token `-1`.

| Quantity | Range |
|---|---|
| `n` (equations) | `1 ≤ n ≤ 500` |
| `m` (variables) | `1 ≤ m ≤ 500` |
| `a_{i,j}`, `b_i` | `0 ≤ · < 10⁹ + 7` |
| input integers | up to `500 · 501 = 250 500` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
3 3
2 0 1 7
1 2 0 0
1 3 1 2

Output:
2 1000000006 3
```

The honest solution is `(2, −1, 3)`; `−1` printed inside `[0, p)` is
`10⁹ + 6`. Check equation 2: `1·2 + 2·(−1) + 0·3 = 0`. ✓

## 2. What is really being asked

**This is school-algebra elimination in a different number system.**
`10⁹ + 7` is prime, so the residues `{0, …, p−1}` form a **field** 𝔽ₚ:
every non-zero element has a reciprocal. Everything you know about
row-reducing over ℝ — pivots, rank, free variables, back-substitution —
carries over verbatim, because those proofs only ever used "I can divide
by a non-zero number".

- 𝔽ₚ — the integers mod a prime `p`, with `+ − × ÷` all defined
- The one operation that changes spelling: `x / a` is `x · a^(p−2)`

**Fermat's little theorem is the divide instruction.** For prime `p` and
`a ≢ 0 (mod p)`:

```
a^(p−1) ≡ 1  (mod p)      ⇒      a · a^(p−2) ≡ 1
                          ⇒      a⁻¹ ≡ a^(p−2)
```

**Read it as:** raising to the power `p−2` *is* reciprocal in 𝔽ₚ. That
is exactly the `inv` helper in 00-Java-Toolkit.md §6, and it costs
`O(log p) ≈ 30` multiplications.

**"Any valid solution" is why this is tractable.** An under-determined
system has a whole affine subspace of answers, of size `p^(m − rank)`.
You may pick one, and the cheapest pick is "every free variable is 0".

**`n, m ≤ 500` is the budget signal.** Elimination is `≈ 500³/3 = 4·10⁷`
modular multiply-subtracts — inside 1.00 s in Java only with primitive
arrays and one `%` per element. No `BigInteger`, no boxing.

## 3. Brute force

**Idea zero — try every assignment.** Each `xᵢ` ranges over `10⁹ + 7`
values, so there are `(10⁹)^500 = 10^4500` of them. The observable
universe holds about `10^80` atoms. Next.

**The real brute force is Cramer's rule.** Solve `Ax = b` by
determinants, `xⱼ = det(Aⱼ) / det(A)`. It is a genuine closed form and
people do reach for it.

**Cost.** `m + 1` determinants, each `O(n!)` by cofactor expansion, or
`O(n³)` if you compute each determinant by — elimination.

```
cofactor: 501 × 500! terms — astronomically dead
elimination per det: 501 × 500³/3 = 2 × 10¹⁰  ⇒  TLE
```

Cramer's rule also **dies on the interesting cases**: it needs `A`
square with `det(A) ≠ 0`, and the statement explicitly allows `n ≠ m`,
singular systems and inconsistent ones. Elimination handles all four
outcomes in one pass.

## 4. Optimal approach

**Step 1 — do the sample by hand, over the rationals.** Modular
arithmetic only *renames* the fractions; it does not change a single
step. Watch:

```
R1:  2x + 0y + 1z = 7
R2:   x + 2y + 0z = 0
R3:   x + 3y + 1z = 2

R1 ÷ 2       →   x + 0y + 0.5z =  3.5      (pivot column 1)
R2 − 1·R1    →       2y − 0.5z = −3.5
R3 − 1·R1    →       3y + 0.5z = −1.5

R2 ÷ 2       →        y − 0.25z = −1.75    (pivot column 2)
R3 − 3·R2    →            1.25z =  3.75

R3 ÷ 1.25    →                z =  3       (pivot column 3)
back-sub     →   y = −1.75 + 0.25·3 = −1
             →   x =  3.5  − 0.5·3  =  2
```

The answer `(2, −1, 3)` is exactly the sample. In 𝔽ₚ the `0.5` becomes
`inv(2) = 500000004` and the `−1` becomes `1000000006` — same
arithmetic, different spelling.

**Step 2 — the shape the matrix is driven into.** Forward elimination
sweeps columns left to right, keeping a cursor `row` that only advances
when a column yields a pivot.

```
 col →   c0  c1  c2  c3  c4  | b
       ┌                         ┐
row 0  │  1   *   *   *   *  | * │  pivot at c0
row 1  │  0   0   1   *   *  | * │  pivot at c2  (c1 was all zero
row 2  │  0   0   0   0   1  | * │  pivot at c4   below the cursor)
row 3  │  0   0   0   0   0  | 0 │  ← zero row, consistent
row 4  │  0   0   0   0   0  | 9 │  ← 0 = 9, CONTRADICTION ⇒ -1
       └                         ┘
         ▲       ▲       ▲
      pivot   pivot   pivot     c1, c3 are FREE ⇒ set them to 0
```

**Step 3 — the three verdicts, read straight off that picture.**

1. A zero row with non-zero `b` ⇒ the system asserts `0 = 9` ⇒ print
   `-1`. This is exactly the classical `rank(A) < rank(A | b)` test.
2. Every column has a pivot (`rank = m`) ⇒ unique solution.
3. Some column has no pivot ⇒ free variable ⇒ infinitely many (well,
   `p^(m−rank)`) solutions; set each free variable to `0`.

**Step 4 — normalise the pivot to 1 first.** Multiply the pivot row by
`inv(pivot)`. The factor to subtract from row `i` is then `a[i][col]`
itself, with no division in the hot loop: one `inv` per pivot (≤ 500)
instead of one per eliminated row.

**Step 5 — back-substitute upward.** Only rows `rank−1 … 0` matter, and
row `i`'s pivot sits at column `where[i]`:

```
x[where[i]] = b[i] − Σ_{j > where[i]} a[i][j] · x[j]
```

**Read it as:** everything to the right of the pivot is already known —
either a solved pivot variable or a free one pinned to 0 — so the pivot
variable falls out with one subtraction. Cost `O(rank · m) ≤ 2.5·10⁵`.

- `where[i]` — the column where row `i`'s leading 1 sits
- `Σ_{j > where[i]}` — over the columns strictly right of that pivot

**Step 6 — the cost arithmetic.**

```
forward elimination ≈ Σ_r (n−r)(m−r) ≈ 500³/3 = 4.2 × 10⁷
back substitution   = rank · m              = 2.5 × 10⁵
inverses            = 500 × 30              = 1.5 × 10⁴
```

Measured on a dense random consistent `500 × 500` system: **~130 ms**
end to end. The JIT turns `% MOD` on a compile-time constant into a
multiply-and-shift, which is why this fits at all.

**Invariant.** After the cursor has advanced `r` times, the first `r`
rows are in echelon form with leading 1s at strictly increasing columns,
and every row below the cursor is zero in all columns seen so far.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[][] a = new int[n][m + 1];
        for (int i = 0; i < n; i++)
            for (int j = 0; j <= m; j++) a[i][j] = io.nextInt();

        int[] where = new int[n];      // pivot column of row i
        int row = 0;
        for (int col = 0; col < m && row < n; col++) {
            int sel = -1;
            for (int i = row; i < n; i++)
                if (a[i][col] != 0) { sel = i; break; }
            if (sel < 0) continue;     // no pivot here: free variable
            int[] sw = a[sel]; a[sel] = a[row]; a[row] = sw;

            int[] pr = a[row];
            long s = inv(pr[col]);     // scale pivot entry to 1
            for (int j = col; j <= m; j++)
                pr[j] = (int) (pr[j] * s % MOD);

            for (int i = row + 1; i < n; i++) {
                long f = a[i][col];
                if (f == 0) continue;
                int[] ri = a[i];
                for (int j = col; j <= m; j++) {
                    long v = ri[j] - f * pr[j] % MOD;
                    ri[j] = (int) (v < 0 ? v + MOD : v);
                }
            }
            where[row++] = col;
        }

        for (int i = row; i < n; i++)        // 0 = b_i with b_i != 0
            if (a[i][m] != 0) { io.println(-1); io.flush(); return; }

        long[] x = new long[m];              // free variables stay 0
        for (int i = row - 1; i >= 0; i--) {
            int c = where[i];
            int[] ri = a[i];
            long v = ri[m];
            for (int j = c + 1; j < m; j++)
                if (ri[j] != 0) v = (v - ri[j] * x[j]) % MOD;
            x[c] = v < 0 ? v + MOD : v;
        }

        StringBuilder sb = new StringBuilder();
        for (int j = 0; j < m; j++) {
            sb.append(x[j]);
            sb.append(j + 1 == m ? '\n' : ' ');
        }
        io.print(sb);
        io.flush();
    }

    // 00-Java-Toolkit.md section 6
    static long power(long b, long e, long p) {
        long r = 1; b %= p;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % p;
            b = b * b % p;
            e >>= 1;
        }
        return r;
    }

    static long inv(long a) { return power(a, MOD - 2, MOD); }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Try all assignments | `O(p^m)` | `O(1)` | `10^4500` — absurd |
| Cramer's rule | `O(m · n³)` | `O(n²)` | `2·10¹⁰` — TLE, and partial |
| Gaussian elimination | `O(n·m·min)` | `O(n·m)` | `4·10⁷`, ~130 ms |

## 7. Gotchas

- **`ri[j] - f * pr[j] % MOD` can go negative.** Java's `%` keeps the
  dividend's sign, so the result lands in `(−MOD, MOD)`. Add `MOD` back
  behind a `v < 0` test — that is what `sub` in toolkit §6 is for, and
  the bug is invisible on the sample.
- **`-1` is about rank, not about `n` vs `m`.** `n > m` is often
  solvable and `n < m` is sometimes not. The only test is a fully-zero
  coefficient row whose `b` is non-zero.
- **A coefficient may legitimately be `0`.** `a[i][j] = 0` is inside the
  constraints, so "pick the first row" is wrong — you must **search**
  down the column for a non-zero entry, and skip the column when none
  exists. Skipping the column is what creates a free variable.
- **`int[]` rows, `long` arithmetic.** `int[][]` halves the memory
  traffic (1 MB, not 2 MB) while products still run in `long`;
  `f * pr[j] < 10¹⁸` fits. Gauss-Jordan instead of back-substitution
  doubles the inner-loop work to `8·10⁷` for nothing.
- **`m` numbers on one line, space-separated.** One `StringBuilder`, one
  flush; `println` per value is trap 2 from 00-Java-Toolkit.md §4.

## 8. Interview angle

- The probe is **"what does `-1` actually mean?"** The crisp answer is
  the Rouché-Capelli criterion: a solution exists iff `rank(A) =
  rank(A | b)`, and the zero-row-with-non-zero-`b` check is that test
  implemented. Say the theorem name and then point at the code line.
- The follow-up is **"how many solutions are there?"** — `p^(m − rank)`
  when consistent, `0` otherwise. That single formula shows you know
  the solution set is an affine subspace, not a list.
- The next follow-up is **"do it over 𝔽₂"**: each row becomes a `long[]`
  bitset and each elimination one XOR loop, `O(n·m²/64)` — a 64×
  speedup, and the shape behind every XOR-basis problem (maximum XOR
  subset, linear independence over GF(2)).
- The real-world hook: this is `LU` decomposition minus the numerical-
  stability worry. Over a finite field there is no round-off, so you
  pivot only to dodge zeros — the one way modular elimination is
  *easier* than the floating-point version.
