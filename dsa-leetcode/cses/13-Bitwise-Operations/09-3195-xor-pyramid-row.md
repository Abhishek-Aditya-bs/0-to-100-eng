# 09. Xor Pyramid Row

> **CSES 3195** · [Task page](https://cses.fi/problemset/task/3195)
> **Difficulty** ★★★★★ · **Pattern** binary lifting a linear operator
> **LeetCode cousin** none — pure CP (binary lifting, LC 1483 family)
> **Harness** FastIO required

## 1. The problem

The same xor pyramid once more: each number is the `XOR` of the two
numbers directly below it. Given the bottom row and a number `k`, print
the whole of the **`k`-th row counted from the top**.

**Input.** Line 1: `n` and `k`. Line 2: `n` integers `a₁ … aₙ`.

**Output.** `k` integers — that row, left to right.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ n` |
| `aᵢ` | `1 ≤ aᵢ ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

```
Input                  Output
8 5                    1 10 5 1 8
2 10 5 12 9 5 1 5
```

Rows counted from the top have `1, 2, 3, …` elements, so row `k = 5`
has five of them. It is the marked row here:

```
 from top  from bottom
   k=1        r=7                  9
   k=2        r=6                15   6
   k=3        r=5              4  11  13
   k=4        r=4           11  15   4   9
   k=5   ►    r=3            1  10   5   1   8
   k=6        r=2         7   6  12   9   8   0
   k=7        r=1       8  15   9   5  12   4   4
   k=8        r=0    2  10   5  12   9   5   1   5
```

## 2. What is really being asked

**Convert the index first, before anything else.** Row `k` from the top
is `m = n − k` levels *above the bottom*, and it holds `n − m = k`
elements. In the sample `m = 8 − 5 = 3`. Get this backwards and every
later step is right but the answer is wrong.

**Each output is a windowed XOR with Lucas weights.** Element `j` of a
row `m` levels up is the apex of the sub-pyramid over
`a[j] … a[j+m]`, so by files 07 and 08,

```
b[j] = ⊕  a[j + i]     over all i with  (i & m) == i
```

**Read it as:** slide a fixed stencil of width `m+1` along the bottom
row; the stencil's holes sit at the submasks of `m`.

- `⊕` — bitwise XOR
- `(i & m) == i` — Lucas at `p = 2`, the submask test

**That stencil is the obstacle.** Unlike file 08 the index is `j + i`,
an *offset*, not `j | i` — this is a convolution along a line, not an
aggregation on the subset lattice, so the SOS sweep does not apply. The
stencil can also be huge: `m = 131 071` has `2¹⁷` holes.

**The way out is that climbing is a linear operator.** Let `L` map a
row to the row above it. Climbing `m` levels is `Lᵐ`, and `Lᵐ` factors
along the binary digits of `m`. That is binary lifting — the same trick
as jumping `2^t` ancestors at a time in a tree.

## 3. Brute force

**Build the pyramid row by row until you reach level `m`.** One fold
per level, stop early, print.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
worst case m ≈ n/2:  n·m = 2·10⁵ · 10⁵ = 2·10¹⁰ XORs
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**The Lucas stencil is not the fix either.** Applying the formula from
section 2 literally costs `k · 2^popcount(m)`. Adversarial input makes
both factors large at once:

```
m = 131 071 = 2¹⁷−1  ⇒  popcount 17  ⇒  2¹⁷ = 131 072 holes
k = n − m   = 68 929
work = 68 929 · 131 072 ≈ 9·10⁹     ⇒  still TLE
```

## 4. Optimal approach

**Step 1 — one climb of `2^t` levels touches only two cells.** Pascal
mod 2 on a power-of-two row is hollow, because the submasks of a single
bit are just `0` and that bit:

```
 m=1   1   1
 m=2   1   0   1
 m=4   1   0   0   0   1
 m=8   1   0   0   0   0   0   0   0   1
```

**Read it as:** climbing `2^t` levels at once is exactly
`new[j] = cur[j] ⊕ cur[j + 2^t]`, and the row shortens by `2^t`.

**Step 2 — factor the climb along the bits of `m`.** `L` is linear, so
powers of `L` compose in any order:

```
climb 3  = climb 1, then climb 2          (3  = 011₂)
climb 13 = climb 1, then 4, then 8        (13 = 1101₂)
```

At most `⌊log₂ n⌋ + 1 = 18` stages, each a single linear scan.

**Step 3 — trace the sample.** `n = 8`, `k = 5`, so `m = 3 = 11₂`:

```
 stage   len                  row
 ------------------------------------------------------
 start    8    2  10   5  12   9   5   1   5     (r = 0)
 climb 1  7       8  15   9   5  12   4   4      (r = 1)
 climb 2  5          1  10   5   1   8           (r = 3)
```

`8 = 2 ⊕ 10` in the first stage; `1 = 8 ⊕ 9` in the second, which
expands to `(2⊕10) ⊕ (5⊕12)` — the four-hole stencil of `m = 3`.

**Step 4 — do it in place, forwards.** Stage `t` writes slot `j` while
reading slot `j + 2^t`, which is always *ahead* of the write cursor and
therefore still holds its old value. So a plain increasing `j` loop is
safe; no scratch array, no copy.

**Step 5 — bits stay independent.** All of this is still 30 separate
`0/1` pyramids stacked in one `int`, run in parallel by the hardware.
The stencil for bit 3 and the stencil for bit 0 are the same Sierpinski
pattern; the `int` XOR does 30 of them per instruction.

**Invariant.** After the stages for bits `0 … t` of `m`, the array's
first `len` slots hold the pyramid row `(m mod 2^{t+1})` levels above
the bottom, and `len = n − (m mod 2^{t+1})`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        int m = n - k;          // levels to climb; row k has k cells
        int len = n;
        for (int t = 0; (1 << t) <= m; t++) {
            if (((m >> t) & 1) == 0) continue;
            int step = 1 << t;
            len -= step;
            // reads are ahead of writes, so in place is safe
            for (int j = 0; j < len; j++) a[j] ^= a[j + step];
        }

        for (int j = 0; j < k; j++) {
            io.print(a[j]);
            io.print(j + 1 < k ? " " : "\n");
        }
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

        void print(Object o) { sb.append(o); }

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
| Fold row by row | `O(n·m)` | `O(n)` | `2·10¹⁰` ops — TLE |
| Lucas stencil per cell | `O(k·2^pc(m))` | `O(n)` | `9·10⁹` ops — TLE |
| Binary lifting | `O(n log n)` | `O(n)` | `3.6·10⁶` — instant |

`pc(m)` is `popcount(m)`. The winner does at most `18` passes over an
array that only ever shrinks, so the true count is below `18n`.

## 7. Gotchas

- **`m = n − k`, and `k` counts from the top.** The single most common
  wrong answer here is using `k` as the climb. Sanity-check with
  `k = n` (climb `0`, echo the input) and `k = 1` (climb `n−1`, one
  number, which must equal the answer to problem 2419).
- **`m = 0` must run zero stages.** The guard `(1 << t) <= m` is false
  immediately at `m = 0`; a `t <= 17` loop with an inner `if` works too,
  but `while (m > 0) { ... m >>= 1; }` written carelessly shifts `len`
  below zero. Assert `len == k` after the loop while developing.
- **Update forwards, never backwards.** `a[j] ^= a[j + step]` is safe
  only because writes trail reads. Reversing the loop reads slots that
  were already folded and silently produces garbage on `m ≥ 3`.
- **`int` throughout.** `aᵢ ≤ 10⁹ < 2³⁰`, XOR never widens a value, and
  `n`, `k`, `m`, `step` all fit easily. `1 << t` with `t ≤ 17` is fine;
  only `t ≥ 31` would overflow the shift.
- **`k` numbers out, space separated.** Accumulate in one
  `StringBuilder` — `2·10⁵` `println` calls is trap 2 of the toolkit.

## 8. Interview angle

- **The probe is "can you turn repeated application into a power?"**
  Once you say "the level map is linear, so climbing `m` levels is `Lᵐ`,
  and `Lᵐ = L^{2^a}·L^{2^b}·…`", you have shown the real skill. The
  Pascal-mod-2 picture is just the evidence that `L^{2^t}` is cheap.
- **Expect "why not matrix exponentiation?"** Because the operator is a
  shift-invariant stencil, so its `2^t`-th power is described by two
  indices, not by an `n × n` matrix. State the `O(n³ log m)` cost of the
  naive answer and then this `O(n log n)` one.
- **The follow-up is "now answer q queries of different k".** Rebuilding
  per query is `O(q n log n)`; the better answer keeps the `log n`
  intermediate rows from a single bottom-up pass and recombines, or
  sorts queries by `m` and reuses prefixes of the lifting.
- **Transfers to** binary lifting in general — LC 1483 (Kth Ancestor of
  a Tree Node), sparse tables, and fast exponentiation of any linear
  recurrence.
