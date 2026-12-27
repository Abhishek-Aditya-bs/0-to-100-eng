# 04. Number of Subset Xors

> **CSES 3211** · [Task page](https://cses.fi/problemset/task/3211)
> **Difficulty** ★★★★☆ · **Pattern** rank of a GF(2) basis
> **LeetCode cousin** none — pure CP (cousin in spirit: LC 1863)
> **Harness** FastIO required

## 1. The problem

Given `n` integers, look at the xor of every one of the `2ⁿ` subsets
(the empty subset xors to `0`). How many **distinct** values appear?

**Input.** Line 1: `n`. Line 2: `x₁ x₂ … xₙ`.

**Output.** One integer — the number of distinct subset xors.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` | answer is *not* `2ⁿ` in general |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` | `10⁹ < 2³⁰`, so 30 bit columns |
| Time limit | 1.00 s | |
| Answer bound | `≤ 2³⁰ = 1 073 741 824` | fits `int`, but use `long` |

**Example**

```
Input
3
3 6 5

Output
4
```

`3 ⊕ 6 = 5` and `3 ⊕ 5 = 6`, so the three inputs generate only
`{0, 3, 5, 6}` — the third number was already reachable from the first
two, and eight subsets collapse onto four values.

## 2. What is really being asked

**This is `03-3191` with the question changed, not the algorithm.**
Same objects: 30-bit integers read as vectors over `GF(2)`, xor read as
vector addition, "subset xor" read as "linear combination with 0/1
coefficients". The reachable set is the **span** of the inputs. Last
problem asked for the largest element of that span; this one asks for
its **size**.

**And the size of a span is decided entirely by its dimension.** A
subspace of `GF(2)³⁰` with dimension `r` — call `r` the **rank** of the
input set — contains exactly `2ʳ` vectors. Not approximately: exactly.
So the entire problem is *"compute the rank"*, and rank is what Gaussian
elimination hands you for free as a side effect: count the pivots.

**Why `2ʳ` and not something messier.** Pick a basis `v₁ … vᵣ`. Every
element of the span is `c₁v₁ ⊕ … ⊕ cᵣvᵣ` for some bit-vector `c`, so
there are at most `2ʳ` elements. And the map `c ↦ value` is injective,
which is proved in section 4 with nothing but "look at the top bit".
At most `2ʳ` and at least `2ʳ` gives exactly `2ʳ`.

**The corollary worth carrying away:** each reachable value is produced
by exactly `2ⁿ⁻ʳ` different subsets. That is rank-nullity — the subsets
xoring to `0` form a subspace of dimension `n − r` — and it is the fact
that makes the next problem, `05-3192-k-subset-xors.md`, tractable.

## 3. Brute force

*"Loop over all `2ⁿ` masks, xor each subset, drop the results in a
`HashSet`, print its size."* Correct and instantly fatal:

```
n = 2·10⁵  ⇒  2ⁿ masks, a number with ~60 000 digits
```

The repair attempt is to work in **value space** instead: keep
`boolean[1 << 30]` marking reachable values, and for each new `xᵢ` mark
`v ⊕ xᵢ` for every currently reachable `v`. That is a correct closure,
and it is still dead:

```
flags = 2³⁰ booleans = 1 073 741 824 bytes ≈ 1 GB  (limit 512 MB)
work  = 30 useful inputs × 2³⁰ = 3·10¹⁰ ops ≈ 300 s  (limit 1.00 s)
```

MLE and TLE at once. Both brute forces fail for the same reason: they
enumerate the `2³⁰` **points** of the space when the answer only needs
its 30 **axes**.

## 4. Optimal approach

**Step one — row-reduce, exactly as in `03-3191`.** Insert each value,
strip it with the pivots already held from the top bit down, and install
whatever survives in the slot of its own highest set bit:

```
 insert 3 (0011) : top bit 1, slot free   → basis[1] = 3, rank 1
 insert 6 (0110) : top bit 2, slot free   → basis[2] = 6, rank 2
 insert 5 (0101) : top bit 2 taken
                   5 ⊕ basis[2] = 0011
                   top bit 1 taken
                   3 ⊕ basis[1] = 0000    → dependent, rank stays 2
```

The echelon matrix, with the pivot columns marked:

```
  slot | vector    b3 b2 b1 b0
  -----+--------------------------
   b2  |  6   =     0  1  1  0
   b1  |  3   =     0  0  1  1
                    ↑  ↑  ↑
                    │  │  └── pivot: knob number 2
                    │  └───── pivot: knob number 1
                    └──────── no pivot here, so bit 3 is
                              never independently settable
```

**Read it as:** each pivot column is one free binary knob; the rank is
the number of knobs; every other column is a dependent consequence of
them.

**Step two — turn the knobs and count.** With `r = 2` knobs there are
`2² = 4` settings, and every setting lands on a different value:

```
  c₂ c₁ | c₂·6 ⊕ c₁·3 | value
  ------+-------------+-------
   0  0 |  —          |   0
   0  1 |  3          |   3
   1  0 |  6          |   6
   1  1 |  6 ⊕ 3      |   5
```

- `cᵢ ∈ {0, 1}` — whether basis vector `i` is included
- the four values `{0, 3, 5, 6}` are exactly the sample's answer

**Why no two settings collide — the whole proof, in three lines.** Take
two different coefficient vectors `c ≠ c'` and let `b` be the **highest
pivot slot** where they disagree. Xor the two resulting values: every
agreeing term cancels, leaving the xor of the basis vectors at the
disagreeing slots. The highest of those is `basis[b]`, whose top set bit
is `b`, and every other surviving term has top set bit `< b`. So bit `b`
of the difference is `1`, the difference is non-zero, and the two values
are distinct. ∎

**The steps.**

1. Run the same insert routine as `03-3191`, incrementing `rank` each
   time a value claims a free slot.
2. Ignore the basis contents entirely — only the count matters.
3. Print `2ʳᵃⁿᵏ` as `1L << rank`.

**Invariant.** After processing input `i`, `rank` equals the dimension
of `span(x₁ … xᵢ)`, and the number of distinct xors reachable from the
prefix seen so far is `2ʳᵃⁿᵏ`.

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
        int rank = 0;

        for (int i = 0; i < n; i++) {
            int v = io.nextInt();
            for (int b = B - 1; b >= 0 && v != 0; b--) {
                if (((v >> b) & 1) == 0) continue;
                if (basis[b] == 0) {   // a new independent direction
                    basis[b] = v;
                    rank++;
                    v = 0;
                    break;
                }
                v ^= basis[b];         // kill bit b, keep descending
            }
            // v == 0 here means x_i was already in the span
        }

        io.println(1L << rank);        // 1L: rank can reach 30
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
| Masks + `HashSet` | `O(2ⁿ · n)` | `O(2ⁿ)` | never finishes |
| Reachable flags | `O(30 · 2³⁰)` | `O(2³⁰)` | ~300 s and 1 GB |
| Basis rank | `O(n · B)` | `O(B)` | `6·10⁶` ops, ~40 ms |

The whole state is `int[30]` plus one counter. Note the input is read in
a single streaming pass — the `xᵢ` array is never stored, which is worth
saying out loud because it makes the solution `O(1)` in extra memory.

## 7. Gotchas

- **Print `1L << rank`, not `1 << rank`.** With `rank = 30` the `int`
  form still works, but the habit is one keystroke from disaster: at
  `rank = 31` or beyond, `1 << 31` is `Integer.MIN_VALUE`. Any variant
  with `xᵢ ≤ 10¹⁸` makes that a wrong answer, not a crash.
- **Zeros are not a special case, but they are a trap in reverse.** A
  `0` input reduces to `0` immediately and never claims a slot, so
  `rank` is untouched — correct, because `0` was already reachable via
  the empty subset. Input `0 0 0` must print `1`, not `0` or `8`.
- **The empty subset counts.** The answer always includes `0`, so it is
  at least `1` and `rank = 0` is a legitimate outcome. A solution that
  starts its count at `0` distinct values is off by one on every input.
- **`rank` counts installs, not inputs.** Incrementing once per element,
  or once per `v ^= basis[b]` reduction, both give garbage. It increments
  in exactly one place: the branch that writes into a free slot.
- **`B = 30` is load-bearing.** `10⁹ < 2³⁰`; a `B = 29` basis leaves the
  top bit unreduced and reports an inflated rank on inputs near `10⁹`.

## 8. Interview angle

- **What is probed:** whether "count the distinct results" makes you
  reach for a set, or for a dimension. The senior answer names
  rank-nullity before writing any code: `2ʳ` distinct values, each hit
  by `2ⁿ⁻ʳ` subsets, and `2ʳ · 2ⁿ⁻ʳ = 2ⁿ` accounts for every subset.
- **The follow-up they ask next** is *"now list the `k` smallest of
  those values"* — which is exactly `05-3192-k-subset-xors.md`, and
  needs the basis reduced one step further, into RREF.
- **The nice closed form they may fish for:** the **sum** over all `2ⁿ`
  subset xors is `2ⁿ⁻¹ · (x₁ | x₂ | … | xₙ)`. Bit `b` is set in exactly
  half the subsets whenever at least one input has it, and in none
  otherwise — pure per-bit-column reasoning again. That is LC 1863,
  which brute-forces it at `n ≤ 12`.
- **Transfers to:** connectivity-style counting where the answer is
  `2^(components)`, and any "how many reachable states" question whose
  operation is associative, commutative and self-inverse.
