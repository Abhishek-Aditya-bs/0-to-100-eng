# 03. Maximum Xor Subset

> **CSES 3191** · [Task page](https://cses.fi/problemset/task/3191)
> **Difficulty** ★★★★☆ · **Pattern** linear basis over GF(2)
> **LeetCode cousin** none — pure CP (nearest: LC 1863, `n ≤ 12` brute)
> **Harness** FastIO required

## 1. The problem

Given `n` integers, pick any subset (the empty subset is allowed) and
xor its members together. Report the largest value you can reach.

**Input.** Line 1: `n`. Line 2: `x₁ x₂ … xₙ`.

**Output.** One integer — the maximum xor over all `2ⁿ` subsets.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` | `2ⁿ` subsets — enumeration is dead |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` | `10⁹ < 2³⁰`, so 30 bit columns |
| Time limit | 1.00 s | |
| Memory limit | 512 MB | the answer needs 30 ints |

**Example**

```
Input
4
1 6 12 6

Output
13
```

`12 ⊕ 1 = 13`. Adding either `6` would flip bit 2 off and bit 1 on,
which is a net loss, so `13` is the ceiling.

## 2. What is really being asked

**A 30-bit integer is a vector, and xor is vector addition.** Read
`xᵢ` as a column of 30 bits — a vector in `(ℤ/2ℤ)³⁰`, usually written
`GF(2)³⁰`. Adding two such vectors coordinate-wise with no carry is
exactly what xor does, because `1 + 1 = 0` in `GF(2)`. Every bit column
is its own independent arithmetic, which is the whole reason this
section exists.

**So "xor of a subset" means "linear combination with 0/1
coefficients".** Choosing a subset `S` means choosing a coefficient
`cᵢ ∈ {0, 1}` for each input. In `GF(2)` those are the *only* scalars,
so *every* linear combination is a subset xor and vice versa. The set of
reachable values is therefore the **span** of the input vectors — a
linear subspace, with all the structure that word carries.

**Which means `n` is a lie.** A subspace of `GF(2)³⁰` has dimension at
most 30. However many inputs arrive, at most 30 of them are linearly
independent; the other `n − 30` are xors of vectors we already hold and
add nothing. The real size of this problem is **30**, not `2·10⁵`.

**The tool is Gaussian elimination**, the same algorithm from linear
algebra, with `GF(2)` arithmetic: "subtract a multiple of the pivot row"
becomes plain `^=`, and no division or floating point appears anywhere.
The result is a **linear basis** — 30 slots, slot `b` holding a vector
whose highest set bit is `b`.

## 3. Brute force

*"Enumerate every subset, xor it, keep the maximum."* Correct, two
lines with a bitmask loop, and unusable:

```
n = 2·10⁵  ⇒  2ⁿ subsets, a number with ~60 000 digits
Java does ~10⁸ ops/s ⇒ heat death of the universe (limit 1.00 s)
```

The second-guess brute force is closer but still dead: keep a
`boolean[1 << 30]` of reachable values and, for each new `xᵢ`, mark
`v ⊕ xᵢ` for every `v` currently reachable. That is a correct
closure computation costing `O(n · 2³⁰)` time and **1 GB** of flags —
TLE and MLE together. Both failures come from working in the *value*
space (`2³⁰` points) instead of the *dimension* space (30 axes).

## 4. Optimal approach

**Step one — see the input as a bit matrix.** One row per number, one
column per bit:

```
         b3 b2 b1 b0
   1  :   0  0  0  1
   6  :   0  1  1  0
  12  :   1  1  0  0
   6  :   0  1  1  0     ← equals row "6" above: dependent
```

**Step two — row-reduce it.** Insert each row; strip it with the
pivots already held, from the top bit down. Whatever survives is new and
claims the slot of its own highest set bit:

```
 insert  1 (0001) : top bit 0, slot free  →  basis[0] = 1
 insert  6 (0110) : top bit 2, slot free  →  basis[2] = 6
 insert 12 (1100) : top bit 3, slot free  →  basis[3] = 12
 insert  6 (0110) : top bit 2 taken, 6 ⊕ basis[2] = 0
                    nothing survives      →  dependent, drop it
```

The basis, in row-echelon form, with one empty slot:

```
 slot | vector      b3 b2 b1 b0
 -----+----------------------------
  b3  | 12     =     1  1  0  0
  b2  |  6     =     0  1  1  0
  b1  | (none) =     -  -  -  -
  b0  |  1     =     0  0  0  1
```

**Read it as:** `basis[b]` is either `0` or a reachable value whose
**highest** set bit is exactly `b`; no two basis vectors share a highest
bit. Rank here is 3, so the span holds `2³ = 8` distinct values.

**Step three — greedy from the top bit down.** Start at `res = 0` and
walk `b = 29 … 0`, taking `basis[b]` whenever that turns bit `b` on:

```
 b | basis[b] | res before | take? | res after
 --+----------+------------+-------+------------
 3 | 1100     | 0000       | yes   | 1100 = 12
 2 | 0110     | 1100       | no  ① | 1100 = 12
 1 | ----     | 1100       | --  ② | 1100 = 12
 0 | 0001     | 1100       | yes   | 1101 = 13
```

① bit 2 of `res` is already `1`; xoring `basis[2]` would clear it.
② the slot is empty, so bit 1 is not independently controllable.

**Why the greedy is provably optimal, not just plausible.** Walk down
from the top and look at bit `b` at the moment we reach it:

- basis vectors in slots **above** `b` were already decided; their
  contribution to bit `b` is fixed and cannot be revisited;
- basis vectors in slots **below** `b` have highest set bit `< b`, so
  they cannot touch bit `b` at all;
- therefore `basis[b]` is the **only remaining lever** on bit `b`.

So the decision at bit `b` is independent of every decision still
ahead, and `2ᵇ > 2ᵇ⁻¹ + … + 2⁰` says turning bit `b` on beats anything
the lower bits could ever repay. Greedy is forced.

**Invariant.** After processing input `i`, `span(basis) = span(x₁…xᵢ)`,
and every non-zero `basis[b]` has highest set bit exactly `b`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int B = 30;        // 10^9 < 2^30, so bits 29..0

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        // basis[b]: a value whose top set bit is b, else 0
        int[] basis = new int[B];

        for (int i = 0; i < n; i++) {
            int v = io.nextInt();
            for (int b = B - 1; b >= 0 && v != 0; b--) {
                if (((v >> b) & 1) == 0) continue;
                if (basis[b] == 0) {   // new independent direction
                    basis[b] = v;
                    v = 0;
                    break;
                }
                v ^= basis[b];         // kill bit b, keep descending
            }
            // v == 0 here means x_i was already in the span
        }

        int res = 0;
        for (int b = B - 1; b >= 0; b--) {
            // take basis[b] only when it switches bit b ON
            if (basis[b] != 0 && ((res >> b) & 1) == 0) {
                res ^= basis[b];
            }
        }

        io.println(res);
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
| Enumerate subsets | `O(2ⁿ · n)` | `O(n)` | absurd — never finishes |
| Reachable-value set | `O(n · 2³⁰)` | `O(2³⁰)` | TLE **and** 1 GB MLE |
| Linear basis | `O(n · B)` | `O(B)` | `6·10⁶` ops, ~40 ms |

`B = 30`, so the basis is thirty `int`s — **120 bytes**. The input is
larger than the data structure by four orders of magnitude, which is the
tell that the state space was never `n` to begin with.

## 7. Gotchas

- **`B = 30` because `10⁹ < 2³⁰ = 1 073 741 824`.** Set `B = 31` and
  nothing breaks; set `B = 29` and the top bit of any `xᵢ ≥ 2²⁹` is
  never reduced, so `basis` silently stores non-echelon rows and the
  greedy returns a wrong, smaller answer.
- **The `v != 0` guard belongs in the loop condition.** Without it the
  loop keeps scanning after `v` reaches `0`, which is harmless but
  wastes the early exit that makes the pass cheap.
- **Do not `break` out of the insert loop after `v ^= basis[b]`.** Only
  the "installed a new pivot" branch terminates. Reducing at bit `b`
  leaves a smaller `v` that may still claim a lower free slot.
- **The empty subset is allowed, so the answer is never negative** and
  `res = 0` is a legal output — it happens exactly when every `xᵢ` is
  `0`. No special case needed; the greedy already returns `0`.
- **Use `int`, not `long`, and never `Integer`.** Boxing 2·10⁵ values
  through a `List<Integer>` costs the order of magnitude that trap 6 in
  `00-Java-Toolkit.md` warns about, for zero benefit here.

## 8. Interview angle

- **What is probed:** whether you can say the words *"the subset xors
  form a vector space over GF(2), so the answer depends only on a basis
  of dimension ≤ 30"*. That sentence is the interview. Everything after
  it is twenty lines of Gaussian elimination that the interviewer
  already believes you can write.
- **The follow-up they ask next** is one of the three siblings, and all
  three reuse this exact `basis` array: how *many* distinct subset xors
  (`2ʳᵃⁿᵏ` — see `04-3211-number-of-subset-xors.md`), the `k` smallest
  of them (`05-3192-k-subset-xors.md`), and the **minimum** non-zero
  subset xor (the smallest non-zero value in the span, which needs a
  fully reduced basis, not just echelon form).
- **The trap follow-up:** *"now do maximum xor of a subset of a
  subarray, with updates."* The basis is mergeable — the span of a union
  is the span of the two bases — so it sits in a segment tree node at
  `O(30)` ints per node and `O(30²)` per merge. Naming that mergeability
  is what separates "I memorised a template" from "I know what this is".
- **Transfers to:** every problem where an operation is associative,
  commutative, and self-inverse. Rank, span, and independence are the
  vocabulary; xor is just the addition.
