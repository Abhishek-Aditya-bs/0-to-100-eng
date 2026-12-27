# 22. Throwing Dice

> **CSES 1096** · [Task page](https://cses.fi/problemset/task/1096)
> **Difficulty** ★★★★☆ · **Pattern** Companion matrix exponentiation
> **LeetCode cousin** Combination Sum IV (LC 377) at absurd `n`
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

You throw a six-sided die repeatedly and add up the results. Count the
ordered sequences of throws whose total is exactly `n`. Print the count
mod `10⁹ + 7`.

**Input.** One line with one integer `n`.

**Output.** One integer — the number of sequences, mod `10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` (target sum) | `1 ≤ n ≤ 10¹⁸` |
| die faces | 1 … 6 |
| modulus | `10⁹ + 7` (prime) |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
8

Output:
125
```

Order matters: `2+6` and `6+2` are two different sequences. All 125 of
them are counted, from `1+1+1+1+1+1+1+1` up to `2+6`.

## 2. What is really being asked

**Despite the dice, nothing here is probabilistic.** There is no
expected value and no real-number output — it is a plain count, printed
as an exact integer modulo a prime. Do not reach for `printf("%.6f")`.

**It is the staircase count with six step sizes.** Define `f(n)` as the
number of ordered ways to hit `n`. Condition on the *last* throw: it
was a 1, 2, 3, 4, 5 or 6, so

```
f(n) = f(n−1) + f(n−2) + f(n−3) + f(n−4) + f(n−5) + f(n−6)
```

with `f(0) = 1` (the empty sequence) and `f(k) = 0` for `k < 0`.

**And `n ≤ 10¹⁸` says: do not iterate.** This is a linear recurrence of
order 6, so it is a 6×6 matrix power — the same trick as file 21
(Fibonacci), widened from a 2×2 to a *companion matrix*.

**Naming the object is the interview.** "Order-6 linear recurrence,
companion matrix, binary exponentiation, `O(6³ log n)`" is a complete
answer before you write a line.

## 3. Brute force

Fill `f[0..n]` with a rolling window of the last six values. Six adds
and one modulo per step, `O(1)` memory.

**Cost.** Time `O(n)`, space `O(1)`.

```
n = 10¹⁸ steps × ~7 ops = 7·10¹⁸ operations
Java does ~10⁸ simple ops/s  ⇒  ~2·10³ centuries  ⇒  TLE
```

The genuinely naive version — recursing over every possible last
throw with no memo — is worse: the call tree has as many leaves as
there are sequences, and `f(n)` grows like `1.9836ⁿ`, so it dies
around `n = 40`. The `O(n)` DP is the right baseline and it is still
`10¹⁰` times too slow.

## 4. Optimal approach

**Step 1 — compute the first few by hand.** It is worth seeing where
the powers of two stop:

```
 n     0  1  2  3  4   5   6   7    8
f(n)   1  1  2  4  8  16  32  63  125
                            ↑    ↑
              each is 2× the previous  until the
              window loses f(0) at n = 7  (64 − 1 = 63)
```

`f(8) = 63 + 32 + 16 + 8 + 4 + 2 = 125`, the sample answer.

**Step 2 — make the state a vector.** A single number is not enough
state; the recurrence needs the last six values. So carry

```
v(n) = ( f(n), f(n−1), f(n−2), f(n−3), f(n−4), f(n−5) )
```

**Step 3 — one step is the companion matrix.**

```
      ┌                  ┐   ┌      ┐     ┌      ┐
      │ 1  1  1  1  1  1 │   │ f(n) │     │f(n+1)│
      │ 1  0  0  0  0  0 │   │f(n−1)│     │ f(n) │
 M =  │ 0  1  0  0  0  0 │ · │f(n−2)│  =  │f(n−1)│
      │ 0  0  1  0  0  0 │   │f(n−3)│     │f(n−2)│
      │ 0  0  0  1  0  0 │   │f(n−4)│     │f(n−3)│
      │ 0  0  0  0  1  0 │   │f(n−5)│     │f(n−4)│
      └                  ┘   └      ┘     └      ┘
```

**Read it as:** the top row is the recurrence itself (all six
coefficients are 1 because every die face is allowed exactly once);
the sub-diagonal identity block below it just shifts the window down.

- `M` — the companion matrix of the recurrence, size 6×6
- the sub-diagonal `1`s copy `f(n−i)` into slot `i+1`

**Step 4 — pick the seed so the answer falls out.** Take
`v(0) = (f(0), f(−1), …, f(−5)) = (1, 0, 0, 0, 0, 0)`, which is the
first basis vector. Then `v(n) = Mⁿ · v(0)`, and because `v(0)` is a
basis vector,

```
f(n) = ( Mⁿ · v(0) )[0] = (Mⁿ)[0][0]
```

**Read it as:** with that seed you do not even need the vector — the
top-left entry of the matrix power is the answer.

**Check it on the sample.** `M⁸[0][0]` should be 125. Squaring gives
`M¹ → M² → M⁴ → M⁸` in three multiplications; `8 = 1000` in binary, so
exactly one of them is multiplied into the result. Running it prints
`125`.

**Step 5 — binary exponentiation, matrices this time.** Identical loop
to `power` in 00-Java-Toolkit.md §6, with `*` replaced by 6×6
multiply. Cost: `2 · 6³ · log₂(10¹⁸) ≈ 2 · 216 · 60 ≈ 26 000`
multiply-adds. Microseconds.

**Invariant.** At every iteration, `result · matrix^(remaining bits)`
equals `M^n`; the loop moves exponent bits one at a time from the
matrix into the result.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int K = 6;               // die faces = order

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long n = io.nextLong();
        long[][] m = new long[K][K];
        for (int j = 0; j < K; j++) m[0][j] = 1;      // top row
        for (int i = 1; i < K; i++) m[i][i - 1] = 1;  // shift block
        long[][] r = identity();
        while (n > 0) {
            if ((n & 1) == 1) r = mul(r, m);
            m = mul(m, m);
            n >>= 1;
        }
        io.println(r[0][0]);              // (M^n)[0][0] = f(n)
        io.flush();
    }

    static long[][] identity() {
        long[][] e = new long[K][K];
        for (int i = 0; i < K; i++) e[i][i] = 1;
        return e;
    }

    // i-k-j order: b is walked row-wise, which is cache friendly
    static long[][] mul(long[][] a, long[][] b) {
        long[][] c = new long[K][K];
        for (int i = 0; i < K; i++) {
            for (int k = 0; k < K; k++) {
                long aik = a[i][k];
                if (aik == 0) continue;   // companion is sparse
                for (int j = 0; j < K; j++) {
                    c[i][j] = (c[i][j] + aik * b[k][j]) % MOD;
                }
            }
        }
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Recurse, no memo | `O(1.98ⁿ)` | `O(n)` | dies at `n ≈ 40` |
| Rolling DP | `O(n)` | `O(1)` | `10¹⁸` steps — TLE |
| Matrix power | `O(k³ log n)` | `O(k²)` | ~2.6·10⁴ ops — AC |

`k = 6` here, so `k³ log n` is a constant for all practical purposes.

## 7. Gotchas

- **Reduce inside the triple loop, not after.** `aik * b[k][j]` alone
  reaches `10¹⁸`; adding six of those raw would reach `6·10¹⁸`, which
  still fits a `long` — but the same code with `k = 100` (file 23)
  would overflow. Reduce every accumulation and the routine is safe at
  any `k`.
- **`f(0) = 1`, not 0.** The empty sequence is one way to make 0. Seed
  it wrong and every answer is 0.
- **`n` is a `long`.** `10¹⁸` does not fit an `int`; `nextInt` would
  truncate silently.
- **Do not print a probability.** The output is an exact count mod a
  prime. There is no floating-point formatting anywhere in this task,
  and `125` must print as `125`, not `125.000000`.
- **Fresh `c` array per multiply.** Accumulating into `a` while reading
  `a` silently corrupts the result from the third bit onward.
- **The matrix is sparse — exploit it if you like.** Five of the six
  rows have a single `1`. The `if (aik == 0) continue` guard is enough;
  hand-unrolling buys nothing at `k = 6`.

## 8. Interview angle

- The probe is **"same staircase question, but `n = 10¹⁸`"**. The
  expected move is: write the order-6 recurrence, build the companion
  matrix, binary-exponentiate. Naming "companion matrix" out loud is
  the signal they are listening for.
- The follow-up is **"the die is weighted / some faces are banned"** —
  only the top row changes (`c₁ … c₆` instead of all `1`s), everything
  else is identical. That is the point of the companion form.
- The nastier follow-up is **"`k` is now 1000"** — `k³ log n` becomes
  `10⁹ · 60`, too slow, and the fix is Kitamasa or polynomial
  multiplication mod the characteristic polynomial, `O(k² log n)`.
  Knowing the name is enough at senior level.
- Transfers to LC 70, LC 377 (Combination Sum IV) and LC 935 (Knight
  Dialer), which is literally this problem on a 10-state graph.
