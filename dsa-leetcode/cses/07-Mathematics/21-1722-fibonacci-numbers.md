# 21. Fibonacci Numbers

> **CSES 1722** · [Task page](https://cses.fi/problemset/task/1722)
> **Difficulty** ★★★☆☆ · **Pattern** Matrix exponentiation, 2×2
> **LeetCode cousin** Fibonacci Number (LC 509) at absurd `n`
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

The Fibonacci sequence is `F₀ = 0`, `F₁ = 1`, and
`Fₙ = Fₙ₋₁ + Fₙ₋₂`. Given `n`, print `Fₙ` modulo `10⁹ + 7`.

**Input.** One line with one integer `n`.

**Output.** One integer — `Fₙ mod (10⁹ + 7)`.

| Quantity | Range |
|---|---|
| `n` | `0 ≤ n ≤ 10¹⁸` |
| modulus | `10⁹ + 7` (prime) |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
10

Output:
55
```

`F₀..F₁₀ = 0,1,1,2,3,5,8,13,21,34,55` — the tenth term is 55, and it
is under the modulus so no reduction is visible.

## 2. What is really being asked

**The number `10¹⁸` is the whole problem.** Everyone knows the
recurrence. The question is whether you can advance a linear
recurrence `10¹⁸` steps in about 60 operations instead of `10¹⁸` of
them.

**A linear recurrence is a matrix, and a matrix is a number.** Once
you write one step of the recurrence as a matrix-vector product, `n`
steps is that matrix raised to the `n`-th power — and powers submit to
binary exponentiation exactly the way integer powers do.

**This is the template file for the whole linear-algebra track.** File
23 (Graph Paths I) is the same machinery with a `k × k` adjacency
matrix instead of a fixed 2×2; if you can rebuild this one from
memory, that one is a change of constants.

**Nothing here is about Fibonacci.** Any recurrence of the form
`xₙ = c₁xₙ₋₁ + … + c_k xₙ₋ₖ` becomes a `k × k` matrix by the same
construction. Say that in an interview and you have answered the real
question.

## 3. Brute force

Loop: keep two variables, add, shift, repeat `n` times, reducing mod
`10⁹+7` each step so nothing overflows.

**Cost.** Time `O(n)`, space `O(1)`.

```
n = 10¹⁸ iterations
Java does ~10⁸ simple ops/s  ⇒  10¹⁰ s ≈ 317 years  ⇒  TLE
```

Note that the *naive* version is worse still: recursion on
`fib(n-1) + fib(n-2)` with no memo is `O(φⁿ)` and dies at `n ≈ 45`.
The `O(n)` loop is the honest baseline — it is correct, it is optimal
for `n ≤ 10⁷`, and it is `10¹⁰` times too slow here.

## 4. Optimal approach

**Step 1 — one step as a matrix.** Stack the last two terms in a
column vector and read off what one step does:

```
┌       ┐   ┌      ┐   ┌      ┐
│ 1   1 │   │  Fₙ  │   │ Fₙ₊₁ │
│ 1   0 │ · │ Fₙ₋₁ │ = │  Fₙ  │
└       ┘   └      ┘   └      ┘
```

**Read it as:** the top row *is* the recurrence (`Fₙ + Fₙ₋₁`), and the
bottom row just shifts the window down by one.

- `M` — the 2×2 matrix `[[1,1],[1,0]]`
- the state vector holds a sliding window of the last two terms

**Step 2 — `n` steps is `Mⁿ`.** Applying the matrix `n` times to the
seed vector `(F₁, F₀) = (1, 0)` gives `(Fₙ₊₁, Fₙ)`. Equivalently, the
matrix power itself carries the answer:

```
       ┌            ┐
 Mⁿ  = │ Fₙ₊₁   Fₙ  │        so  Mⁿ[0][1] = Fₙ
       │  Fₙ   Fₙ₋₁ │
       └            ┘
```

This holds for `n = 0` too: `M⁰` is the identity, and its `[0][1]`
entry is 0, which is `F₀`.

**Step 3 — binary exponentiation on matrices.** Matrix multiplication
is associative, so the same square-and-multiply loop from
00-Java-Toolkit.md §6 works verbatim — only the `*` changes meaning.

**Worked trace, n = 10 = binary 1010.**

```
M¹  = [[1,1],[1,0]]
M²  = M¹·M¹   = [[2,1],[1,1]]
M⁴  = M²·M²   = [[5,3],[3,2]]
M⁸  = M⁴·M⁴   = [[34,21],[21,13]]

10 = 8 + 2  ⇒  M¹⁰ = M⁸ · M²
            = [[34·2+21·1, 34·1+21·1],
               [21·2+13·1, 21·1+13·1]]
            = [[89, 55], [55, 34]]

M¹⁰[0][1] = 55 = F₁₀    ✓
```

Four multiplications instead of ten additions — the win is invisible
at `n = 10` and decisive at `n = 10¹⁸`, where it is 60 squarings.

**Step 4 — keep every entry reduced.** Each entry stays below
`10⁹+7`, so a product is below `10¹⁸` and a sum of two products below
`2·10¹⁸` — inside a signed `long` (`9.2·10¹⁸`) with room to spare.
Reduce once per entry, after the two products are added.

**Invariant.** At the top of every loop iteration,
`result · matrixⁿ_remaining = Mⁿ_original`. The loop transfers powers
from `matrix` into `result` one exponent bit at a time.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long n = io.nextLong();
        long[] m = {1, 1, 1, 0};          // row-major 2x2
        long[] r = {1, 0, 0, 1};          // identity
        while (n > 0) {
            if ((n & 1) == 1) r = mul(r, m);
            m = mul(m, m);
            n >>= 1;
        }
        io.println(r[1]);                 // (M^n)[0][1] = F_n
        io.flush();
    }

    // 2x2 product, entries kept in [0, MOD)
    static long[] mul(long[] a, long[] b) {
        long[] c = new long[4];
        c[0] = (a[0] * b[0] + a[1] * b[2]) % MOD;
        c[1] = (a[0] * b[1] + a[1] * b[3]) % MOD;
        c[2] = (a[2] * b[0] + a[3] * b[2]) % MOD;
        c[3] = (a[2] * b[1] + a[3] * b[3]) % MOD;
        return c;
    }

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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**The faster cousin — fast doubling.** Same `O(log n)`, half the
multiplications, no matrices:

```
F(2k)   = F(k) · ( 2·F(k+1) − F(k) )
F(2k+1) = F(k)² + F(k+1)²
```

**Read it as:** from the pair `(F(k), F(k+1))` you can jump straight to
the pair at `2k` — so you recurse on the bits of `n` top-down. Three
modular multiplies per bit instead of eight. Worth knowing, but the
matrix version is what generalises.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Naive recursion | `O(φⁿ)` | `O(n)` | dies at `n ≈ 45` |
| Iterative loop | `O(n)` | `O(1)` | 10¹⁸ steps — TLE |
| Matrix power | `O(log n)` | `O(1)` | ~60 steps — AC |

`φ` (phi) here is the golden ratio `≈ 1.618`, the growth rate of the
naive call tree.

## 7. Gotchas

- **`n` is a `long`, always.** `10¹⁸` overflows `int` by nine orders
  of magnitude. Reading it with `nextInt` silently truncates and the
  wrong answer looks completely plausible.
- **`n = 0` must print 0.** The `while (n > 0)` loop body never runs,
  `r` stays the identity, and `r[1] = 0`. Verify this rather than
  assuming — many hand-rolled versions seed with `M` instead of `I`
  and print 1.
- **Reduce after adding, not after each product.** `a·b + c·d` with
  all four under `10⁹+7` peaks at `2·10¹⁸`, which still fits. One `%`
  per entry, not two — halves the modulo count, which is the
  expensive instruction here.
- **Allocate a fresh array in `mul`.** Writing results into `a` while
  still reading `a` corrupts the second and later entries; the bug
  shows up only for `n ≥ 3`, past every small test you would try.
- **Reducing `n` by a Pisano period is not the shortcut it looks
  like.** The period of Fibonacci mod `10⁹+7` divides `p² − 1` and is
  roughly `2·10¹⁸` — no smaller than `n`, and finding it costs more
  than the matrix power.

## 8. Interview angle

- The probe is **"now `n` is 10¹⁸"** — the interviewer is checking
  whether you know that a linear recurrence is a matrix power. Draw
  the 2×2 immediately; do not start by optimising the loop.
- The follow-up is **"generalise to a `k`-term recurrence"** — build
  the companion matrix (coefficients in the top row, an identity block
  shifted down below), then the same `O(k³ log n)` power. That is
  literally file 23 in this folder.
- A sharper follow-up is **"why not Binet's closed form?"** Because
  `((1+√5)/2)ⁿ` needs `√5` in the field mod `p`, and even when 5 is a
  quadratic residue the floating-point version loses precision well
  before `n = 80`.
- Transfers to LC 509, LC 70 (Climbing Stairs) and any "count paths of
  length exactly `n`" question where `n` is huge.
