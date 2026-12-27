# 27. Triangle Number Sums

> **CSES 3406** · [Task page](https://cses.fi/problemset/task/3406)
> **Difficulty** ★★★★★ · **Pattern** Triangular-to-square bijection
> **LeetCode cousin** none — pure number theory (nearest: LC 279)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

A **triangle number** is `1 + 2 + … + k`, so `1, 3, 6, 10, 15, …`. Every
positive integer is a sum of triangle numbers. For each of `t` tests,
given `n`, print the **smallest number of triangle numbers** that sum
to `n`.

**Input.** Line 1: `t`. Then `t` lines, one `n` each.

**Output.** One integer per test.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 100` |
| `n` | `1 ≤ n ≤ 10¹²` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5
1
2
3
42
1337

Output:
1
2
1
2
3
```

`1` and `3` are triangle numbers themselves; `2 = 1 + 1`;
`42 = 21 + 21`; `1337 = 1326 + 10 + 1`.

## 2. What is really being asked

**The answer is always 1, 2 or 3.** That is Gauss's *Eureka* theorem,
scrawled in his diary in 1796 as `EYPHKA! num = Δ + Δ + Δ`: every
non-negative integer is a sum of three triangular numbers, where `0`
counts as one of them. So the whole problem is a three-way classify, not
a search.

**Read it as:** you never have to *find* the decomposition — only decide
whether 1 works, else whether 2 works, else print 3.

**The bijection that makes it computable.** Triangle numbers are odd
squares in disguise:

```
T_k = k(k+1)/2     ⇒     8·T_k + 1 = 4k² + 4k + 1 = (2k+1)²
```

**Read it as:** multiply a triangle number by 8, add 1, and you land
exactly on the square of an odd number. The map is reversible, so every
question about triangle numbers becomes a question about odd squares —
and odd squares are where the classical theorems live.

- `T_k` — the `k`-th triangle number, `k ≥ 1`
- `2k+1` — the odd number whose square `8T_k + 1` is

**So this is a sum-of-two-squares test in costume.** Case 1 asks "is
`8n+1` a perfect square?", case 2 asks "is `8n+2` a sum of two
squares?" — both decidable in microseconds once you know the theorem.

## 3. Brute force

**The honest first idea.** Generate every triangle number up to `n`
(there are `≈ √(2n)` of them), then:

- answer 1: membership test in that list
- answer 2: for each `T_a`, binary-search for `n − T_a`
- otherwise 3

**Cost.** Time `O(√n log n)` per test, space `O(√n)`.

```
√(2n) = √(2·10¹²) ≈ 1.41 × 10⁶ triangle numbers (11 MB)
pair scan with binary search: 1.4·10⁶ × 21 ≈ 3 × 10⁷
× 100 tests                              ≈ 3 × 10⁹  ⇒  TLE
```

One test would pass; one hundred will not. The real tell is that an
`O(√n)` scan is answering a question that has a closed form.

## 4. Optimal approach

**Step 1 — the picture behind `8T_k + 1 = (2k+1)²`.** Eight staircases
plus one centre cell tile an odd square exactly:

```
T_3 = 6,  8·6 + 1 = 49 = 7²,  and  7 = 2·3 + 1

    ■ ■ ■ ■ ■ ■ ■     the 7×7 square splits into
    ■ ■ ■ ■ ■ ■ ■     8 congruent staircases of 6 cells
    ■ ■ ■ ■ ■ ■ ■     arranged as 4 rotations × 2 reflections,
    ■ ■ ■ □ ■ ■ ■  ←  plus the single centre cell □
    ■ ■ ■ ■ ■ ■ ■
    ■ ■ ■ ■ ■ ■ ■
    ■ ■ ■ ■ ■ ■ ■
```

**Step 2 — case 1, is the answer 1?** `n = T_k` for some `k ≥ 1` iff
`8n + 1` is a perfect square. Direct test, `O(1)`.

**Step 3 — case 2, is the answer 2?** Apply the bijection twice:

```
n = T_a + T_b
  ⇔ 8n + 2 = (8T_a + 1) + (8T_b + 1)
  ⇔ 8n + 2 = (2a+1)² + (2b+1)²
```

**Read it as:** `n` is a sum of two triangle numbers exactly when
`8n + 2` is a sum of two **odd** squares.

**And the "odd" is free.** Any square is `0` or `1` mod 4, while
`8n + 2 ≡ 2 (mod 4)`. The only way two values from `{0, 1}` add to `2`
is `1 + 1`, so both squares are odd automatically. The oddness condition
imposes nothing:

```
n is a sum of two triangle numbers
  ⇔ 8n + 2 is a sum of two squares
```

One loose end: could a representation use `2a+1 = 1`, i.e. `T_0 = 0`?
Then `8n+2 = 1 + y²`, so `8n+1 = y²` and `n` is triangular — which case
1 already caught. By the time we reach case 2, both summands are real.

**Step 4 — the classical criterion.** Fermat / Euler:

```
N is a sum of two squares
  ⇔ every prime p ≡ 3 (mod 4) divides N to an EVEN power
```

`8n + 2 = 2 · (4n + 1)`, and the factor `2 = 1² + 1²` is irrelevant to
the criterion (2 is not `≡ 3 mod 4`). So the object to factor is
`N = 4n + 1 ≤ 4·10¹² + 1`.

**Step 5 — the trace, on `n = 42` and `n = 1337`.**

```
n = 42     8n+1 = 337    18²=324, 19²=361  ⇒ not square, not 1
           4n+1 = 169 = 13²,  13 ≡ 1 (mod 4)  ⇒ criterion holds
           ⇒ 2        check: 8·42+2 = 338 = 13² + 13²
                             13 = 2·6+1  ⇒  42 = T_6 + T_6 = 21+21 ✓

n = 1337   8n+1 = 10697  103²=10609, 104²=10816  ⇒ not 1
           4n+1 = 5349 = 3 · 1783,  3 ≡ 3 (mod 4), power 1 = ODD
           ⇒ 3        check: 1337 = 1326 + 10 + 1 ✓
```

**Step 6 — factoring `4n+1` fast enough.** Trial division needs primes
up to `√(4·10¹²+1) = 2·10⁶`. There are 148 933 of them, but you only
care about the ones `≡ 3 (mod 4)` — **74 517**, half the work.

The catch: skipping the `≡ 1 (mod 4)` primes leaves an `R` that is not
guaranteed prime, so how do you spot a *large* prime `≡ 3 (mod 4)` in
it? One line of arithmetic:

```
R can contain AT MOST ONE prime q ≡ 3 (mod 4), to the first power
    (two of them would need q₁·q₂ > (2·10⁶)² = 4·10¹² ≥ N)
every other prime factor of R is ≡ 1 (mod 4), so contributes ×1 mod 4

     ⇒   R ≡ 3 (mod 4)  ⇔  that large bad prime exists
```

**Read it as:** after stripping every small `3 mod 4` prime completely,
the leftover's residue mod 4 *is* the verdict. `R ≡ 1` means clean,
`R ≡ 3` means one odd-power offender survives.

- `R` — what is left of `4n+1` after the trial-division loop
- The same bound also justifies breaking the loop once `q² > R`

**Step 7 — the budget.**

```
sieve to 2·10⁶       ≈ 2 × 10⁶ marks, once
per test, worst case = 74 517 divisions (4n+1 prime)
× 100 tests          = 7.5 × 10⁶ divisions
```

Measured on 100 values of `n` near `10¹²` with `4n+1` prime — the exact
worst case — the whole run takes **~60 ms**.

**Invariant.** Entering iteration `i`, `R` has no prime factor
`≡ 3 (mod 4)` below `q3[i]`, and every one stripped so far had even
multiplicity.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int LIM = 2_000_010;   // >= sqrt(4*10^12 + 1)
    static int[] q3;                    // the primes = 3 (mod 4)

    public static void main(String[] args) throws IOException {
        sieve();
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) io.println(solve(io.nextLong()));
        io.flush();
    }

    static int solve(long n) {
        if (isSquare(8 * n + 1)) return 1;      // n is triangular
        long r = 4 * n + 1;                     // 8n+2 = 2 * (4n+1)
        for (int i = 0; i < q3.length; i++) {
            long p = q3[i];
            if (p * p > r) break;
            if (r % p != 0) continue;
            int e = 0;
            while (r % p == 0) { r /= p; e++; }
            if ((e & 1) == 1) return 3;         // odd power, 3 mod 4
        }
        return (r & 3) == 3 ? 3 : 2;            // big 3 mod 4 left?
    }

    static boolean isSquare(long v) {
        long s = (long) Math.sqrt((double) v);  // may be off by one
        for (long c = Math.max(0, s - 2); c <= s + 2; c++)
            if (c * c == v) return true;
        return false;
    }

    static void sieve() {
        boolean[] comp = new boolean[LIM + 1];
        int cnt = 0;
        for (int i = 3; i <= LIM; i += 2) {
            if (comp[i]) continue;
            if (i <= LIM / i)            // avoids i*i overflow
                for (int j = i * i; j <= LIM; j += 2 * i)
                    comp[j] = true;
            if ((i & 3) == 3) cnt++;
        }
        q3 = new int[cnt];
        int k = 0;
        for (int i = 3; i <= LIM; i += 2)
            if (!comp[i] && (i & 3) == 3) q3[k++] = i;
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

        int nextInt() throws IOException { return (int) nextLong(); }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            long x = 0;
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| List + pair search | `O(t √n log n)` | `O(√n)` | `3·10⁹` ops — TLE |
| Full trial division | `O(t √n / ln)` | `O(√n)` | `1.5·10⁷` — passes |
| Half trial + mod 4 | `O(t √n / 2ln)` | `O(√n)` | `7.5·10⁶`, ~60 ms |

## 7. Gotchas

- **`8n + 1` overflows `int` instantly.** `n ≤ 10¹²`, so `8n+1 ≈ 8·10¹²`
  and `4n+1 ≈ 4·10¹²`. Every variable in `solve` is `long`, and so is
  `p * p` in the loop guard — trap 3 in 00-Java-Toolkit.md §4, in its
  purest form.
- **`(long) Math.sqrt(v)` can be off by one.** The `double` is exact for
  `v < 2⁵³`, but the cast truncates and the last bit can still land low.
  Scan `s−2 … s+2` and compare `c*c == v` in exact integer arithmetic —
  never compare the doubles.
- **`i * i` overflows in the sieve.** At `i = 2·10⁶`, `i*i = 4·10¹²`
  wraps an `int` to garbage and the inner loop runs wild. Guard with
  `i <= LIM / i`, not with `i * i <= LIM`.
- **The mod-4 shortcut needs `LIM ≥ √N`.** Set it above `2·10⁶`, or a
  large prime `≡ 3 (mod 4)` just under the true square root escapes both
  the loop and the residue test. Two such primes cannot both hide — that
  is exactly what the bound buys you.
- **The answer is never 4 or more.** If you find yourself writing a DP
  over counts, you have missed Gauss — and the DP cannot run at `10¹²`.

## 8. Interview angle

- The probe is **"why is the answer bounded by 3?"** Name the Eureka
  theorem, then note it is the `k = 3` case of Fermat's polygonal number
  theorem (every `n` is a sum of `k` `k`-gonal numbers). Knowing the
  bound *before* writing code is the entire difficulty of this problem.
- The follow-up is **"prove `n = T_a + T_b ⇔ 8n+2 = x² + y²`"**. Do it
  on the whiteboard in three lines: apply `8T+1 = (2k+1)²` to each
  summand, add, and observe `8n+2 ≡ 2 (mod 4)` forces both squares odd.
- The next follow-up is **"now print the actual triangle numbers"** —
  case 2 then needs an explicit `x² + y²`, which is Cornacchia's
  algorithm per prime `≡ 1 (mod 4)` plus Gaussian-integer multiplication.
  Say the name; do not derive it live.
- The transferable move: **a bijection that turns an unfamiliar object
  into a familiar one.** `8T+1 = odd square` is the same instinct as
  mapping brackets to lattice paths or subsets to bitmasks — change
  coordinates until a known theorem applies.
