# 07. Xor Pyramid Peak

> **CSES 2419** · [Task page](https://cses.fi/problemset/task/2419)
> **Difficulty** ★★★★☆ · **Pattern** Lucas parity of binomials
> **LeetCode cousin** none — pure CP (Pascal's Triangle, LC 118, family)
> **Harness** BufferedReader is fine

## 1. The problem

A **xor pyramid** is built on top of a given bottom row: every number
is the `XOR` of the two numbers directly below it. The row above has
one fewer element, so after `n-1` levels exactly one number is left.
Print that number.

**Input.** Line 1: `n`. Line 2: `n` integers `a₁ … aₙ`, the bottom row.

**Output.** One integer — the value at the peak.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ` | `1 ≤ aᵢ ≤ 10⁹` |
| Levels built | `n - 1` |
| Time / memory | 1.00 s / 512 MB |

```
Input                  Output
8                      9
2 10 5 12 9 5 1 5
```

Because the pyramid grown from that bottom row is:

```
r=7                  9
r=6                15   6
r=5              4  11  13
r=4           11  15   4   9
r=3            1  10   5   1   8
r=2         7   6  12   9   8   0
r=1       8  15   9   5  12   4   4
r=0    2  10   5  12   9   5   1   5   ← input
```

`r` counts levels above the bottom. `8 = 2 ⊕ 10`, `15 = 10 ⊕ 5`, and so
on all the way up to the single `9`.

## 2. What is really being asked

**Do not build the pyramid — count how many times each input reaches
the top.** `XOR` is addition in `GF(2)`: associative, commutative, and
every element is its own inverse. So the peak is a fixed linear
combination of the bottom row, and the only question is *which*
coefficients are `1`.

**Each `aᵢ` reaches the peak along every monotone lattice path.** From
position `i` on the bottom you take `n-1` steps, each step going to the
parent on the left or on the right. The number of such routes is the
binomial coefficient `C(n-1, i)`.

**Over `GF(2)` only the parity of that count matters.** An element that
arrives an even number of times cancels itself out completely. So

```
peak = ⊕  a_i        over all i with  C(n-1, i) odd
```

**Read it as:** XOR together exactly those bottom entries whose path
count to the top is odd; every other entry contributes nothing.

- `⊕` — bitwise XOR
- `C(n-1, i)` — "n-1 choose i", the number of bottom-to-peak routes

**And bits are independent.** Nothing above mentions the *values*, only
the coefficients. Bit 3 of the peak is decided purely by bit 3 of the
bottom row, run through the same `0/1` Pascal triangle. That is the
whole section's theme in one problem:

```
         bit3 bit2 bit1 bit0     value
 a[0] =     0    0    1    0        2
 a[1] =     1    0    1    0       10
 a[2] =     0    1    0    1        5
 a[3] =     1    1    0    0       12
 a[4] =     1    0    0    1        9
 a[5] =     0    1    0    1        5
 a[6] =     0    0    0    1        1
 a[7] =     0    1    0    1        5
 ------------------------------------
 count      3    4    2    5
 parity     1    0    0    1        9   ← peak
```

Here `n-1 = 7` and every `C(7, i)` is odd, so each column is just "is
the number of ones odd?". Columns 3 and 0 are odd, giving `1001₂ = 9`.

## 3. Brute force

**Build the thing.** Keep the current row in an `int[]`, fold it into
the next row, repeat until one element remains. Twelve lines, obviously
correct, and it is exactly what the statement describes.

**Cost.** Time `O(n²)`, space `O(n)`.

```
rows shrink 2·10⁵, 2·10⁵-1, …, 1
total XORs = n²/2 = (2·10⁵)² / 2 = 2·10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

Fine up to `n ≈ 10⁴`. Three orders of magnitude short here.

## 4. Optimal approach

**Step 1 — Pascal's triangle mod 2 is the Sierpinski gasket.** Write
out `C(m, i) mod 2` for the first few `m` and the pattern is immediate:

```
 m=0                1
 m=1              1   1
 m=2            1   0   1
 m=3          1   1   1   1
 m=4        1   0   0   0   1
 m=5      1   1   0   0   1   1
 m=6    1   0   1   0   1   0   1
 m=7  1   1   1   1   1   1   1   1
```

Rows `m = 1, 3, 7, 15, …` (all-ones in binary) are solid. Rows
`m = 1, 2, 4, 8, …` (one bit set) have exactly two ones, at the ends.

**Step 2 — Lucas' theorem names the pattern.** For a prime `p`, Lucas
says `C(m, i)` mod `p` is the product of the digit-wise binomials of
`m` and `i` written in base `p`. At `p = 2` the digits are bits and the
only vanishing digit pair is `C(0, 1) = 0`, so

```
C(m, i) is odd   ⇔   (i & m) == i
```

**Read it as:** the binomial is odd exactly when `i`'s set bits are a
**subset** of `m`'s set bits — you can never "borrow" a bit that `m`
does not have.

- `&` — bitwise AND
- `(i & m) == i` — the standard submask test

Check it against row `m = 6 = 110₂`: submasks are `000, 010, 100, 110`
= `0, 2, 4, 6`, and those are precisely the `1`s printed above.

**Step 3 — one pass, no array.** Put `m = n-1`. Stream the input; for
index `i`, XOR `aᵢ` into the answer iff `(i & m) == i`. Every `i` in
range satisfies `i ≤ m`, so the test is the only work per element.

**Invariant.** After consuming the first `p` inputs, `top` equals the
XOR of every `aᵢ` with `i < p` and `i` a submask of `m` — that is, the
peak of the pyramid restricted to the prefix already read.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = n - 1;            // levels from bottom to peak
        int top = 0;
        for (int i = 0; i < n; i++) {
            int a = io.nextInt();
            // Lucas: C(m,i) odd  <=>  i is a submask of m
            if ((i & m) == i) top ^= a;
        }
        io.println(top);
        io.flush();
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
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

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Build every row | `O(n²)` | `O(n)` | `2·10¹⁰` ops — TLE |
| Enumerate submasks of `m` | `O(2^popcount(m))` | `O(n)` | ≤ `2¹⁸` — OK |
| Lucas submask test (below) | `O(n)` | `O(1)` | `2·10⁵` ops — instant |

The middle row is the classic write-up (`for (s = m; ; s = (s-1) & m)`)
and it is asymptotically better on sparse `m`, but it needs the array
in memory. The straight-line scan is simpler *and* allocation-free.

## 7. Gotchas

- **`n = 1`.** Then `m = 0`, the only index is `i = 0`, and
  `(0 & 0) == 0` holds — the answer is `a₁`. The loop handles it with
  no special case; a hand-rolled "build rows" version usually does not.
- **The test is `(i & m) == i`, not `(i & m) == m`.** The second one
  asks whether `m` is a submask of `i`, which is the wrong direction
  and only ever true at `i = m`.
- **`aᵢ ≤ 10⁹` fits in `int`, and XOR never grows.** No `long` needed
  anywhere here — unusual for this folder, so do not cargo-cult it.
- **Indices are 0-based in the formula.** The statement numbers the row
  `a₁ … aₙ`; Lucas is stated on `i = 0 … n-1`. Off by one here silently
  shifts the whole coefficient mask and still prints a plausible number.
- **The header says `BufferedReader` is fine** — input is a single line
  of `2·10⁵` tokens and output is one integer. The fence still carries
  `FastIO` because it is this folder's default and costs nothing.

## 8. Interview angle

- **The probe is "why can you ignore the values?"** Answer with
  linearity over `GF(2)`: XOR is addition mod 2, the pyramid is a
  linear map, so the peak is `Σ cᵢ·aᵢ` and only `cᵢ mod 2` survives.
  Saying "binomial coefficients" without that sentence sounds memorised.
- **The follow-up is "now do it mod 3"** (each cell the sum of the two
  below, mod 3). Lucas still applies, but with base-3 digits and the
  digit-wise product can be `0, 1` or `2` — the submask shortcut
  disappears and you need real digit arithmetic. Knowing *why* the
  submask test exists is what lets you answer that.
- **Second follow-up: "all peaks of all suffixes"**, which is the next
  file (3194) and turns the single scan into a subset-XOR transform.
- **Transfers to** LC 118/119 (Pascal's Triangle), LC 1178 and any
  problem phrased "count submasks" — `(i & m) == i` is the same test
  that drives SOS DP later in this section.
