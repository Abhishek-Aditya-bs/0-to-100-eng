# 05. K Subset Xors

> **CSES 3192** · [Task page](https://cses.fi/problemset/task/3192)
> **Difficulty** ★★★★★ · **Pattern** RREF basis + rank-nullity multiplicity
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required

## 1. The problem

Take all `2ⁿ` subsets of the input and xor each one (the empty subset
gives `0`). That is a **multiset** of `2ⁿ` values. Print its `k`
smallest members, in increasing order, **with repetitions**.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** `k` integers: the `k` smallest subset xors, increasing.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` | time limit 1.00 s |
| `k` | `1 ≤ k ≤ min(2ⁿ, 2·10⁵)` | `k < 2¹⁸`, which caps a lot |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` | `10⁹ < 2³⁰`, so 30 bit columns |

**Example**

```
Input
4 9
3 5 14 8

Output
0 0 3 3 5 5 6 6 8
```

The four inputs have rank 3, so the 16 subsets land on only 8 distinct
values `{0,3,5,6,8,11,13,14}` — each hit exactly `2⁴⁻³ = 2` times. The
first nine entries of that doubled, sorted list are the answer.

## 2. What is really being asked

**Every duplicate is accounted for by one number.** From
`04-3211-number-of-subset-xors.md`: the reachable values form a span of
dimension `r` holding `2ʳ` values, and rank-nullity says each is
produced by exactly `2ⁿ⁻ʳ` subsets. The multiset is perfectly uniform —
`2ʳ` distinct values, each repeated `m = 2ⁿ⁻ʳ` times — so sorting it is
sorting the distinct values and stamping each `m` times.

**So `k` is really `⌈k/m⌉` distinct values,** and since `k ≤ 2·10⁵`,
`m ≥ k` means the answer is `k` zeros. `2ⁿ` is never represented.

**The hard part is enumerating the span in sorted order** — the `i`-th
smallest element of a `2ʳ`-element subspace without generating all `2ʳ`
of them (`r = 30` means `10⁹` values). The trick: force the basis into
**reduced row echelon form**, and the integer `i` written in binary *is*
the coefficient vector of the `i`-th smallest element. Sorted order
falls out of counting `i = 0, 1, 2, …`.

**Why RREF and not plain echelon.** In echelon form a pivot column can
be `1` in several rows, so taking a high basis vector silently flips a
lower pivot bit and breaks the correspondence. RREF gives each pivot
column to exactly one row, which restores it.

## 3. Brute force

*"Generate all `2ⁿ` subset xors, sort, print the first `k`."* Dead on
arrival. The realistic brute force is the one you try after `04-3211`:
build the basis, enumerate all `2ʳ` span elements by iterating masks,
sort, take the first `⌈k/m⌉`. Time `O(2ʳ·r + 2ʳ log 2ʳ)`, space
`O(2ʳ)`.

```
r can reach 30  ⇒  2³⁰ ≈ 1.07·10⁹ values
storage: 1.07·10⁹ ints = 4.3 GB       (limit 512 MB)
sort:    ~3·10¹⁰ comparisons ≈ 300 s  (limit 1.00 s)
```

MLE and TLE — but the diagnosis is sharper than "too big". We need only
the first `⌈k/m⌉ ≤ 2·10⁵` elements of that sorted list; generating `2ʳ`
to find the smallest `2·10⁵` is the waste. We want **direct indexed
access** to the sorted order.

## 4. Optimal approach

**Step one — echelon basis, exactly as in `03-3191`.** For `3 5 14 8`
the inserts give `basis[1]=3`, `basis[2]=5`, `basis[3]=14`; then `8`
reduces to `0`. Rank `r = 3`.

**Step two — reduce to RREF.** Sweep pivots from the lowest upward and
clear that pivot's column out of every higher row:

```
   echelon                         RREF
        b3 b2 b1 b0                     b3 b2 b1 b0
 b3 14 : 1  1  1  0             b3  8 : 1  0  0  0
 b2  5 : 0  1  0  1     ──►     b2  5 : 0  1  0  1
 b1  3 : 0  0  1  1             b1  3 : 0  0  1  1
         ↑  ↑  ↑                        ↑  ↑  ↑
      column b2 is 1 in two          each pivot column
      rows; so is column b1          is 1 in exactly ONE row
```

`14 ⊕ 3 = 13`, then `13 ⊕ 5 = 8`. The span is untouched — a row was
only replaced by itself xored with other rows.

**Read it as:** in RREF, pivot column `b` is a private switch owned by
`basis[b]`; nothing else in the basis can flip it.

**Step three — index the span by counting.** List the basis vectors by
**ascending pivot**: `v₀ = 3` (pivot b1), `v₁ = 5` (pivot b2),
`v₂ = 8` (pivot b3). Define `value(i) = ⊕ { vⱼ : bit j of i is 1 }`:

```
   i    | vectors taken | value | b3 b2 b1 b0
 -------+---------------+-------+-------------
  000=0 | —             |   0   | 0  0  0  0
  001=1 | v₀            |   3   | 0  0  1  1
  010=2 | v₁            |   5   | 0  1  0  1
  011=3 | v₀ ⊕ v₁       |   6   | 0  1  1  0
  100=4 | v₂            |   8   | 1  0  0  0
                                  ↑  ↑  ↑
                                  │  │  └── always = bit 0 of i
                                  │  └───── always = bit 1 of i
                                  └──────── always = bit 2 of i
```

**Read it as:** read the value's pivot columns from the top down and you
have spelled out `i` in binary. The non-pivot columns are junk carried
along for the ride.

- `vⱼ` — the basis vector whose pivot is the `j`-th smallest pivot bit
- `value(i)` is strictly increasing in `i`, proved next

**The proof that `value` is increasing — three lines.** Take `i ≠ i'`
and let `j` be the **highest index where they differ**, say `i` has the
`1`. Above pivot `pⱼ`, both values get identical contributions (every
`vⱼ'` with `j' > j` is taken by both, and every `vⱼ''` with `j'' < j`
has top bit `< pⱼ`), so they agree there. At pivot `pⱼ` itself, RREF
says only `vⱼ` carries that column, so the bit equals the coefficient:
`1` for `value(i)`, `0` for `value(i')`. Hence `value(i) > value(i')`. ∎

**Step four — stamp each value `m` times,** stopping after `k`
numbers, with `need = ⌈k/m⌉`:

```
sample: n = 4, r = 3, m = 2^(4-3) = 2, k = 9, need = ⌈9/2⌉ = 5
output  = 0 0 | 3 3 | 5 5 | 6 6 | 8     ← truncated at 9
```

**Never compute `2ⁿ⁻ʳ` literally** — `n − r` reaches `199 970`. Stop the
doubling once `m ≥ k`; from there `need = 1` and the answer is `k` zeros.

**Invariant.** After the RREF sweep `vⱼ` is the unique basis vector
containing pivot column `pⱼ`, so `value(0) < … < value(2ʳ−1)`
enumerates the span in sorted order.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int B = 30;        // 10^9 < 2^30, so bits 29..0

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();

        // basis[b]: a value whose top set bit is b, else 0
        int[] basis = new int[B];
        int r = 0;

        for (int i = 0; i < n; i++) {
            int v = io.nextInt();
            for (int b = B - 1; b >= 0 && v != 0; b--) {
                if (((v >> b) & 1) == 0) continue;
                if (basis[b] == 0) {
                    basis[b] = v; r++; v = 0; break;
                }
                v ^= basis[b];
            }
        }

        // echelon -> RREF: pivot column b must be 1 in one row only
        for (int b = 0; b < B; b++) {
            if (basis[b] == 0) continue;
            for (int c = b + 1; c < B; c++) {
                if (basis[c] != 0 && ((basis[c] >> b) & 1) == 1) {
                    basis[c] ^= basis[b];
                }
            }
        }

        int[] v = new int[r];       // pivots in ascending order
        int t = 0;
        for (int b = 0; b < B; b++) {
            if (basis[b] != 0) v[t++] = basis[b];
        }

        // mult = min(2^(n-r), something >= k) — never 2^199970
        long mult = 1;
        for (int s = n - r; s > 0 && mult < k; s--) mult <<= 1;

        long need = (k + mult - 1) / mult, printed = 0;
        outer:
        for (int i = 0; i < need; i++) {
            int val = 0;
            for (int j = 0; j < r; j++) {
                if (((i >> j) & 1) == 1) val ^= v[j];
            }
            for (long c = 0; c < mult; c++) {
                if (printed > 0) io.print(" ");
                io.print(val);
                if (++printed == k) break outer;
            }
        }
        io.println();
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md) ----------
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

        void print(Object o)   { sb.append(o); }
        void println()         { sb.append('\n'); }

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
| All `2ⁿ` subsets | `O(2ⁿ · n)` | `O(2ⁿ)` | never finishes |
| Basis, then sort `2ʳ` | `O(2ʳ · r)` | `O(2ʳ)` | 4.3 GB, ~300 s |
| RREF + indexed walk | `O((n+k)·B + B²)` | `O(B + k)` | measured 0.16 s |

The `k·B` term is `2·10⁵ × 30 = 6·10⁶`: recomputing `value(i)` from
scratch each time. A Gray-code walk makes it `O(k)` and is not needed.

## 7. Gotchas

- **`2ⁿ⁻ʳ` overflows anything.** At `n = 2·10⁵, r = 30` the true
  multiplicity has 60 000 digits. Cap the doubling with `mult < k`; it
  then runs at most 18 times, since `k ≤ 2·10⁵ < 2¹⁸`.
- **Plain echelon is not enough — RREF is mandatory.** Skip the
  reduction sweep and `value(i)` stops being monotone: with
  `basis[3]=14` still carrying column b1, `value(1)=3` but
  `value(4)=14 > value(5)=14 ⊕ 3 = 13`. The output comes out
  unsorted on exactly this sample.
- **Order the basis by ascending pivot,** or `i` counts with its bits
  reversed and the output is the right multiset in the wrong order.
- **The output has repetitions.** It is a multiset: printing the
  distinct values gives `0 3 5 6 8 11 13 14` here — wrong at index 1.
- **Never `println` per value.** `k = 2·10⁵` calls to
  `System.out.println` is trap 2 in `00-Java-Toolkit.md`: one
  `StringBuilder`, one flush.

## 8. Interview angle

- **What is probed:** indexing a combinatorial object in sorted order
  without materialising it — "the `i`-th smallest without generating the
  first `i − 1`" is the shape of every order-statistics question.
- **The follow-up:** *"the `k`-th smallest **distinct** subset xor"* —
  drop the multiplicity, return `value(k−1)` in `O(r)`. Then *"the
  maximum"* is `value(2ʳ−1)`, which must agree with `03-3191`.
- **The theory underneath is rank-nullity.** Subsets xoring to `0` form
  the kernel, of dimension `n − r`; the fibres over each value are its
  cosets. "Cosets of the kernel all have the same size" is the
  one-sentence proof that the multiset is uniform.
- **Transfers to:** `k`-th lexicographic combination (factorial number
  system), `k`-th smallest in a sorted matrix, and every problem solved
  by making the encoding order-preserving, so that counting in binary
  walks the answers in order.
