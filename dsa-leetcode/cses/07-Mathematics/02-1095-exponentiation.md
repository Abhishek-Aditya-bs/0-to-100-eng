# 02. Exponentiation

> **CSES 1095** · [Task page](https://cses.fi/problemset/task/1095)
> **Difficulty** ★★☆☆☆ · **Pattern** Binary exponentiation mod p
> **LeetCode cousin** Pow(x, n) (LC 50) — identical halving recursion,
> without the modulus
> **Harness** FastIO required

---

## 1. The problem

Given `n` pairs `(a, b)`, print `a^b mod (10⁹+7)` for each. The
statement fixes the convention `0⁰ = 1`.

**Input.** First line `n`; then `n` lines, each with `a` and `b`.
**Output.** `n` lines, one value per pair.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `a`, `b` | `0 ≤ a, b ≤ 10⁹` |
| Modulus | `10⁹ + 7`, prime |
| Time limit | 1.00 s |

**Example.**

```
Input
3
3 4
2 8
123 123

Output
81
256
921450052
```

`3⁴ = 81` and `2⁸ = 256` are both below the modulus so they print as
themselves; `123¹²³` has 258 digits, and `921450052` is its remainder.

---

## 2. What is really being asked

**The answer never exists as a number.** `123¹²³` has 258 digits;
`(10⁹)^(10⁹)` has about nine billion. The modulus is not decoration —
it is the only reason the problem is finite.

**Modular arithmetic is a ring homomorphism, and that is the licence
you need.** Reducing mod `m` commutes with `+` and `×`:

```
(x · y) mod m = ((x mod m) · (y mod m)) mod m
```

**Read it as:** you may reduce at every intermediate step instead of
at the end, so no partial product ever exceeds `m²`.

- `m = 10⁹+7` ⇒ `m² ≈ 10¹⁸ < 9.2·10¹⁸` — a signed `long` holds it
- this is exactly the `mul` helper in 00-Java-Toolkit.md §6

**Then the only question is how many multiplications.** Multiplying
`a` in `b` times is `10⁹` per query; squaring turns that into
`log₂ b ≈ 30`.

---

## 3. Brute force

**The honest first idea: multiply `a` in, `b` times, reducing each
step.** It is correct, it never overflows, and it is what everyone
writes first.

**Cost.** Time `O(n · b)`, space `O(1)`.

```
n · b = 2·10⁵ × 10⁹ = 2 × 10¹⁴ multiplications
Java does ~10⁸ simple ops/s  ⇒  ~2·10⁶ s ≈ 23 days
                              ⇒  TLE (limit 1.00 s)
```

**Read it as:** the loop is off by fourteen orders of magnitude on the
worst case; the modulus made the *numbers* small but did nothing for
the *count* of operations.

**`BigInteger` is not the fix either.** `modPow` really is `O(log b)`,
but it allocates per query and runs ~10× slower than `long` maths —
on `2·10⁵` queries, the gap between 0.2 s and a timeout.

---

## 4. Optimal approach

Write the exponent in binary and split the power along the bits:

```
    a^13  =  a^(8+4+1)  =  a⁸ · a⁴ · a¹
                   13 = 1 1 0 1  (binary)
                         8 4 2 1
                         ↑ ↑   ↑
                         keep these powers of a
```

The powers of `a` you need are `a¹, a², a⁴, a⁸, …`, and each is the
square of the one before. So one pass over the bits of `b`, lowest bit
first, both squares the running base and multiplies it into the
result when the bit is set.

**Worked trace — `3¹³` (no modulus, so you can check it by hand):**

```
 bit(LSB first)   base b        result r
 ─────────────────────────────────────────────
 start            3             1
 1                3             1 · 3    = 3
 0                3²  = 9       3
 1                9²  = 81      3 · 81   = 243
 1                81² = 6561    243·6561 = 1594323
```

**Read it as:** the base doubles its exponent every row; the result
only absorbs a row when that row's bit of `13 = 1101₂` is a one, and
`3 · 81 · 6561 = 3^(1+4+8) = 3¹³ = 1594323`.

- `LSB first` — the loop consumes `e & 1`, then does `e >>= 1`
- with a modulus you insert `% m` after each multiply; nothing else
  changes

**The steps.**

1. `r = 1`, `b = a mod m`.
2. While `e > 0`: if `e` is odd, `r = r · b mod m`.
3. `b = b · b mod m`; `e = e >> 1`.
4. Return `r`.

**Invariant.** At the top of every iteration,
`r · b^e ≡ a^(original e) (mod m)`. The loop shrinks `e` to zero while
keeping that product fixed, so `r` ends holding the answer.

**The `0⁰` case is free.** With `b = 0` the loop body never runs and
`r` is still `1` — exactly the convention the statement asks for.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        while (n-- > 0) {
            int a = io.nextInt();           // a, b <= 1e9 fit an int
            int b = io.nextInt();
            io.println(power(a, b, MOD));   // b == 0 gives 1
        }
        io.flush();
    }

    // binary exponentiation (00-Java-Toolkit.md §6)
    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;   // fits: < m² < 9.2e18
            b = b * b % m;
            e >>= 1;
        }
        return r;
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Multiply `b` times | `O(n · b)` | `O(1)` | 2·10¹⁴ ops, TLE |
| `BigInteger.modPow` | `O(n log b)` | `O(n)` garbage | borderline TLE |
| Binary exponentiation | `O(n log b)` | `O(1)` | ~6·10⁶ ops, AC |

`6·10⁶` `long` multiplications ≈ 10 ms of real work. Everything else
is I/O, which is why the harness matters.

---

## 7. Gotchas

- **`int` accumulators silently wrap.** `r * b` with both near `10⁹`
  is `10¹⁸`; in `int` arithmetic that is garbage, and Java throws
  nothing. Every variable in `power` is a `long` (toolkit trap 3).
- **`Math.pow` is a double** — inexact above `2⁵³`, `Infinity` long
  before `b = 10⁹`, and never the answer to a modular power.
- **Keep `b %= m`** even though `a < m` makes it a no-op here: files
  03 and 07 reuse this helper with a base that does exceed `m`.
- **`0⁰ = 1` is the statement's convention, not a maths law.** Hand-
  special-casing it to `0` fails a hidden test; the bare loop passes.
- **`2·10⁵` lines in and out: FastIO plus one flush.** A `Scanner`
  here times out regardless of the algorithm (traps 1 and 2).

---

## 8. Interview angle

- **What is probed:** whether fast power is muscle memory. It is the
  five-line warm-up that buys the next twenty minutes.
- **The follow-up is always the same two:** "now do `a^(b^c)`" (that
  is file 03 — Fermat on the exponent) and "now compute `a⁻¹ mod p`"
  (`power(a, p−2, p)`, also Fermat).
- **The systems version:** this is the modular exponentiation inside
  RSA and Diffie-Hellman, and the branch on `e & 1` is exactly what
  leaks timing information in a textbook implementation.
- **Transfers to:** LC 50, LC 372, and every linear-recurrence
  problem, where this bit loop drives `O(k³ log n)` matrix power.
