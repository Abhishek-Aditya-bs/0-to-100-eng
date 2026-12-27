# 06. All Subarray Xors

> **CSES 3233** · [Task page](https://cses.fi/problemset/task/3233)
> **Difficulty** ★★★★★ · **Pattern** xor convolution via Walsh-Hadamard
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, list every distinct value that occurs as
the xor of some contiguous non-empty subarray.

**Input.** Line 1: `n`. Line 2: `x₁ x₂ … xₙ`.

**Output.** Line 1: `k`, the count. Line 2: the `k` values, increasing.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` | time limit 1.00 s, memory 512 MB |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁶` | `10⁶ < 2²⁰ = 1 048 576` |
| `k` | `≤ 2²⁰` | the output itself can reach ~8 MB |

**Example**

```
Input
4
5 1 5 9

Output
7
1 4 5 8 9 12 13
```

The ten subarrays produce `5, 4, 1, 8, 1, 4, 13, 5, 12, 9` — seven
distinct values. For example `13` is `[1,5,9]` and `12` is `[5,9]`.

## 2. What is really being asked

**Same opening move as `02-1655`: prefix xors.** With `p₀ = 0` and
`pᵢ = x₁ ⊕ … ⊕ xᵢ`, the xor of `x[l..r]` is `pᵣ ⊕ p₍ₗ₋₁₎`. So the answer
is the set of pairwise xors of the `n + 1` prefix values.

**But the question changed from "the max" to "all of them".** A trie
finds the best partner for one query in `O(20)`; it cannot enumerate the
whole difference set, and enumerating pairs is `4·10¹⁰` — dead.

**The constraint `xᵢ ≤ 10⁶` is the hint.** Every prefix is under `2²⁰`,
so the universe has only `2²⁰` points. The right object is an
**indicator array** `f` with `f[a] = 1` when `a` is a prefix value, and
the question is: for which `v` does some `a` have `f[a] = f[a ⊕ v] = 1`?

**That is a convolution over the xor group,** and xor convolutions
diagonalise under the **Walsh-Hadamard transform** exactly the way
ordinary convolutions diagonalise under the FFT. Transform, square
pointwise, transform back — `O(2²⁰ · 20)` instead of `O(|S|²)`.

## 3. Brute force

*"Take every pair of prefixes, xor them, put the results in a set."*
Correct, four lines, and the only honest first answer.

**Cost.** Time `O(n²)`, space `O(min(n², 2²⁰))`.

```
n = 2·10⁵  ⇒  (n+1)²/2 ≈ 2·10¹⁰ pairs
Java does ~10⁸ simple ops/s  ⇒  ~200 s     (limit 1.00 s)
```

Deduping the prefixes first helps only on degenerate arrays — random
input leaves `|S| ≈ 2·10⁵` and the pair count unchanged. Swapping the
set for a `boolean[2²⁰]` fixes the memory but not the `4·10¹⁰` pairs.

## 4. Optimal approach

**Step one — prefixes, then an indicator over a `2²⁰` universe.**

```
 array  :     5      1      5      9
 prefix : p0=0  p1=5  p2=4  p3=1  p4=8

        b4 b3 b2 b1 b0          S = { 0, 1, 4, 5, 8 }
  p0=0   0  0  0  0  0          f[a] = 1 for a in S, else 0
  p1=5   0  0  1  0  1          (f has 2²⁰ entries; these
  p2=4   0  0  1  0  0           five columns are its 1s)
  p3=1   0  0  0  0  1
  p4=8   0  1  0  0  0
```

Answer `= { a ⊕ b : a, b ∈ S, a ≠ b }`. For the sample that is
`{1,4,5,8,9,12,13}` — for instance `13 = p4 ⊕ p1 = 8 ⊕ 5` is the
subarray `[1,5,9]`, and `12 = p4 ⊕ p2 = 8 ⊕ 4` is `[5,9]`.

**Step two — name the object.** Define

```
 c[v] = Σ over a of  f[a] · f[a ⊕ v]        (the xor convolution)
 W(c) = W(f) · W(f)                         (pointwise, entrywise)
```

**Read it as:** `c[v]` counts the ordered pairs of prefix values whose
xor is `v`, and the Walsh-Hadamard transform `W` turns that convolution
into ordinary entry-by-entry multiplication.

- `Σ over a` — over all `2²⁰` points of the universe
- `W` — defined by the butterfly below; it is its own inverse up to a
  factor of `2²⁰`

**Step three — the butterfly.** One stage of `W` handles one bit
column: pair up the indices that differ only in bit `b`, and replace the
pair `(u, v)` with `(u + v, u − v)`.

```
  index j        (bit b = 0)   u ──┬──► u + v
  index j + 2ᵇ   (bit b = 1)   v ──┴──► u − v

  20 stages × 2¹⁹ butterflies = 2.1·10⁷ long adds in total
```

**A complete trace on a 2-bit universe.** Let `S = {0, 3}`, so
`f = [1, 0, 0, 1]`:

```
 f        = [ 1,  0,  0,  1]
 W(f)     = [ 2,  0,  0,  2]     two butterfly stages
 squared  = [ 4,  0,  0,  4]
 W(sq)    = [ 8,  0,  0,  8]     same transform again
 ÷ 2²     = [ 2,  0,  0,  2]  =  c
```

`c[3] = 2`: the ordered pairs `(0,3)` and `(3,0)`. `c[0] = 2`: the pairs
`(0,0)` and `(3,3)` — **both have `a = b`**, which is the trap in step
four.

**Step four — `v = 0` must not come from `c`.** `c[0] = |S|` always,
since `a ⊕ b = 0` forces `a = b`. So `0` is a subarray xor **iff two
indices share a prefix value** — detected while reading the input. For
every `v ≥ 1`, `c[v] > 0` is the right test.

1. Stream the input, xor into a running prefix `p`, set `f[p] = 1`
   (from `f[0] = 1` for `p₀`), and flag `dup` if `f[p]` was already `1`.
2. Run the butterfly over `f` in place — that is `W(f)`.
3. Square every entry, run the identical butterfly again, then shift
   right by 20. The entries are now the counts `c[v]`.
4. Emit `0` if `dup`, then every `v ≥ 1` with `c[v] > 0`. Array index
   order *is* increasing order, so nothing is sorted.

**Invariant.** After step 3, `c[v]` is the exact number of ordered pairs
`(a, b) ∈ S × S` with `a ⊕ b = v`; the answer reads positivity, not the
count.

**The sibling transform, for free.** The same triple-nested shape with a
different butterfly is **SOS DP** (sum over subsets), which computes
`F[S] = Σ_{T ⊆ S} f[T]`:

```java
// SOS DP: O(2^L · L), the OR-lattice cousin of the code below
for (int b = 0; b < L; b++)
    for (int s = 0; s < (1 << L); s++)
        if (((s >> b) & 1) == 1) f[s] += f[s ^ (1 << b)];
```

Walsh-Hadamard writes `(u+v, u−v)`; SOS writes `(u, u+v)`. One
diagonalises xor convolution, the other OR convolution.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int LOG = 20;             // 10^6 < 2^20
    static final int SIZE = 1 << LOG;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        long[] f = new long[SIZE];         // 8 MB
        f[0] = 1;                          // p0 = 0
        int p = 0;
        boolean dup = false;

        for (int i = 0; i < n; i++) {
            p ^= io.nextInt();
            if (f[p] == 0) f[p] = 1;
            else dup = true;               // repeated prefix => xor 0
        }

        wht(f);
        for (int i = 0; i < SIZE; i++) f[i] *= f[i];
        wht(f);                            // W is its own inverse,
        for (int i = 0; i < SIZE; i++) f[i] >>= LOG;   // up to 2^20

        int k = dup ? 1 : 0;
        for (int v = 1; v < SIZE; v++) if (f[v] > 0) k++;

        io.println(k);
        boolean first = true;
        if (dup) { io.print(0); first = false; }
        for (int v = 1; v < SIZE; v++) {
            if (f[v] > 0) {
                if (!first) io.print(" ");
                io.print(v);
                first = false;
            }
        }
        io.println();
        io.flush();
    }

    // Walsh-Hadamard transform, in place, one stage per bit column
    static void wht(long[] a) {
        for (int len = 1; len < SIZE; len <<= 1) {
            for (int i = 0; i < SIZE; i += len << 1) {
                for (int j = i; j < i + len; j++) {
                    long u = a[j], v = a[j + len];
                    a[j] = u + v;
                    a[j + len] = u - v;
                }
            }
        }
    }

    // ---------- reusable harness (00-Java-Toolkit.md) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder(1 << 23);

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
        void println(Object o) { sb.append(o).append('\n'); }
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
| All prefix pairs | `O(n²)` | `O(2²⁰)` | `~200 s` — TLE |
| Walsh-Hadamard | `O(2²⁰ · 20)` | `O(2²⁰)` | measured 0.23 s |

Running time does **not** depend on `n` past the input scan; it is
fixed by the universe size. A one-element array costs the same as the
largest one — the trade you accept in transform space.

## 7. Gotchas

- **`v = 0` never comes out of `c`.** `c[0] = |S|` always, since
  `a ⊕ b = 0` means `a = b`. Test for a repeated prefix instead. Reading
  `c[0] > 0` prints `0` on every input, including `x = [9]` where the
  only subarray xors to `9`.
- **Use `long`, not `int`.** Forward-transform entries reach `2²⁰`;
  squared they reach `2⁴⁰`. The final un-normalised entries reach
  `2²⁰ · |S|² ≈ 4·10¹⁶` — inside `long`, nowhere near `int`.
- **The inverse transform is the same function.** Do not write a second
  routine halving at every stage; that loses exactness on odd
  intermediates. Run `wht` again and divide once at the end by `2²⁰`.
- **`LOG = 20` is load-bearing.** `10⁶ < 2²⁰`; a variant with
  `xᵢ ≤ 10⁹` needs `LOG = 30` and `2³⁰` longs is 8 GB — at which point
  the transform is the wrong tool and you go back to a trie.
- **Presize the output builder and never sort.** Up to `2²⁰` values of
  7 digits is ~8 MB of text, so `new StringBuilder(1 << 23)` saves two
  dozen array copies; scanning `v` upward already emits them in order.

## 8. Interview angle

- **What is probed:** whether "which values are achievable" registers
  as a **convolution over a group**, not as a search. "Xor convolution,
  so Walsh-Hadamard, `O(U log U)`" is the whole answer; the butterfly is
  eight lines anyone can write once the name is out.
- **The follow-up** is the OR or AND version — *"which values occur as
  `a | b`?"* — which is SOS DP with the `(u, u+v)` butterfly from
  section 4: same cost, same shape. Switching butterflies on demand is
  the real skill.
- **The counting follow-up** — *"how many subarrays xor to each `v`?"* —
  changes `f` from an indicator to a frequency array and reads `c[v]`
  (halved for `v ≠ 0`) directly. The transform itself does not change.
- **The number-theory cousin in this section:** `C(n, k) mod 2` is `1`
  exactly when `(k & n) == k` — Lucas' theorem in base 2. That is why
  Pascal's triangle mod 2 draws the Sierpinski gasket, and it is the
  shortcut behind xor-pyramid problems: the apex of a xor pyramid over
  `n + 1` values is the xor of the `xᵢ` with `(i & n) == i`.
- **Transfers to:** FFT/NTT polynomial multiplication (same
  transform-multiply-invert skeleton), subset-sum convolution, and
  Möbius/zeta transforms on any lattice.
