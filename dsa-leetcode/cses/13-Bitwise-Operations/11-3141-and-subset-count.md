# 11. And Subset Count

> **CSES 3141** · [Task page](https://cses.fi/problemset/task/3141)
> **Difficulty** ★★★★★ · **Pattern** superset SOS + Möbius inversion
> **LeetCode cousin** LC 2044 — Count Number of Maximum Bitwise-OR Subsets
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, count for **every** `k` from `0` to `n`
how many non-empty subsets of the array have bitwise `AND` exactly `k`.
Print the counts modulo `10⁹ + 7`.

**Input.** Line 1: `n`. Line 2: `n` integers `a₁ … aₙ`.

**Output.** `n + 1` integers — the counts for `k = 0, 1, …, n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ` | `0 ≤ aᵢ ≤ n` |
| Universe | `⌈log₂(n+1)⌉ ≤ 18` bits |
| Time / memory | 1.00 s / 512 MB |

```
Input           Output
4               7 4 0 3 1
3 1 3 4
```

There are `2⁴ − 1 = 15` non-empty subsets and the five printed counts
sum to `15`. The three subsets with `AND = 3` are `{a₁}`, `{a₃}` and
`{a₁,a₃}` — the two copies of the value `3`.

## 2. What is really being asked

**`aᵢ ≤ n` is the hint.** Every value fits in 18 bits, and `2¹⁸ =
262 144` masks is an array you can afford to sweep several times.

**Bit `b` of an `AND` is the `AND` of bit column `b`.** Lay the chosen
elements out as rows and the answer falls out of the columns:

```
         bit  3 2 1 0
  a[0] =  3   0 0 1 1
  a[2] =  3   0 0 1 1
  a[1] =  1   0 0 0 1
  ------------------------
  AND        0 0 0 1      a column survives only if EVERY row has a 1
```

**Read it as:** a bit is in the `AND` exactly when it is in every single
chosen element. Nothing couples the columns, so the whole problem is 18
independent yes/no questions glued back together.

**That gives the key equivalence.** For a fixed mask `k`:

```
AND(S) ⊇ k     ⇔     every element of S is a superset of k
```

- `⊇` — "has at least these bits"; `x ⊇ k` means `x & k == k`
- `S` — the chosen non-empty subset

**And "at least" is trivial to count.** Let `c[k]` be how many array
values are supersets of `k`. Any non-empty subset drawn from *those*
`c[k]` elements has `AND ⊇ k`, and no other subset does:

```
atLeast[k] = 2^c[k] − 1
```

**Read it as:** pick any non-empty sub-collection of the qualifying
elements; the `−1` removes the empty subset.

**So: count "at least", then subtract.** "Exactly `k`" is "at least
`k`" minus everything that came out strictly larger — Möbius inversion
over the subset lattice. That is the whole solution.

## 3. Brute force

**Enumerate every subset.** `2ⁿ − 1` subsets, fold the `AND`, bump a
counter. Correct, unusable past `n ≈ 25`: `2^(2·10⁵)` is more than the
atoms in the universe.

**The honest intermediate.** Compute `c[k]` by scanning the array once
per `k`, then get "exactly" from "at least" by walking every superset:

```
c[]  by scanning     : (n+1)·n = 4·10¹⁰ tests   ⇒ ~400 s ⇒ TLE
superset walks       : Σ 2^(18−popcount) = 3¹⁸ ≈ 3.9·10⁸ ⇒ ~4 s ⇒ TLE
```

Both halves are the *same* shape of waste: each mask gathering its own
cone instead of sharing work with its neighbours.

## 4. Optimal approach

**Step 1 — `c[k]` by a superset zeta transform.** Seed `c` with the
frequency table and sweep one bit at a time. A mask that *lacks* bit
`t` absorbs the twin that has it:

```
for each bit t:
    for each mask m with bit t clear:
        c[m] += c[m | 2^t]
```

**Read it as:** to be a superset of `m` you may freely carry any of the
bits `m` does not have; the sweep adds those options in one at a time,
each mask exactly once.

**Step 2 — turn counts into subset counts.** `atLeast[m] = 2^c[m] − 1`,
with `2^i mod (10⁹+7)` precomputed for `i ≤ n`.

**Step 3 — invert.** By construction

```
atLeast[k] = Σ  exact[j]      over all j ⊇ k
```

**Read it as:** every subset whose `AND` is some `j` containing `k` was
counted in `atLeast[k]`, exactly once.

- `exact[j]` — the number we actually want to print

The inverse of a zeta transform on a lattice is its **Möbius
transform**, and on the hypercube it is the *same sweep with a minus*:

```
for each bit t:
    for each mask m with bit t clear:
        exact[m] -= exact[m | 2^t]
```

Run it in place; after `b` passes the array holds `exact`. One-bit
sanity check: `A[0] = e[0]+e[1]`, `A[1] = e[1]`, `A[0]−A[1] = e[0]`.

**Step 4 — trace the sample.** `n = 4`, `a = 3 1 3 4`, `b = 3`:

```
 m         0   1   2   3   4   5   6   7
 cnt       0   1   0   2   1   0   0   0
 c (⊇ m)   4   3   2   2   1   0   0   0
 2^c − 1  15   7   3   3   1   0   0   0
 − bit 0   8   7   0   3   1   0   0   0
 − bit 1   8   4   0   3   1   0   0   0
 − bit 2   7   4   0   3   1   0   0   0
```

Print `m = 0 … 4`: `7 4 0 3 1` ✓. Watch `m = 2`: three subsets have
`AND ⊇ 010₂` (the two `3`s), but all three also have bit `0`, so
subtracting `exact[3] = 3` empties it — correct, no subset ANDs to `2`.

**Step 5 — nothing above `n` can win.** `AND(S)` is a submask of every
element, so it is `≤ min aᵢ ≤ n`; masks in `[n+1, 2^b)` are computed
anyway and never printed.

**Invariant.** After pass `t` of the second sweep, `f[m]` counts the
subsets whose `AND` equals `m` on bits `0 … t` and contains `m` above.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int b = 1;
        while ((1 << b) <= n) b++;   // 2^b > n, so index n exists
        int size = 1 << b;

        int[] c = new int[size];
        for (int i = 0; i < n; i++) c[io.nextInt()]++;

        // superset zeta: c[m] = how many a_i carry all of m's bits
        for (int t = 0; t < b; t++) {
            int bit = 1 << t;
            for (int m = 0; m < size; m++)
                if ((m & bit) == 0) c[m] += c[m | bit];
        }

        int[] pow2 = new int[n + 1];
        pow2[0] = 1;
        for (int i = 1; i <= n; i++)
            pow2[i] = (int) (2L * pow2[i - 1] % MOD);

        int[] f = new int[size];
        for (int m = 0; m < size; m++)
            f[m] = pow2[c[m]] - 1;   // non-empty subsets of them

        // superset Moebius: undo the zeta, leaving "AND exactly m"
        for (int t = 0; t < b; t++) {
            int bit = 1 << t;
            for (int m = 0; m < size; m++)
                if ((m & bit) == 0)
                    f[m] = (f[m] - f[m | bit] + MOD) % MOD;
        }

        for (int k = 0; k <= n; k++) {
            io.print(f[k]);
            io.print(k < n ? " " : "\n");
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
| Enumerate subsets | `O(2ⁿ·n)` | `O(n)` | impossible |
| Scan per `k`, walk cones | `O(n² + 3^b)` | `O(2^b)` | `4·10¹⁰` — TLE |
| Zeta + Möbius | `O(2^b · b)` | `O(2^b)` | `9.4·10⁶` — instant |

`b = 18`, so each sweep is `18 · 262 144 ≈ 4.7·10⁶` iterations and there
are two of them. Three `int[262 144]` arrays cost about 3 MB.

## 7. Gotchas

- **`2^c[m]` needs a precomputed table.** `c[m]` reaches `n = 2·10⁵`,
  so `1 << c[m]` overflows immediately and a per-mask `power()` call
  wastes a `log` factor on `262 144` masks. One `int[n+1]` prefix of
  powers of two, built once, is the right shape.
- **Java's `%` keeps the dividend's sign.** `f[m] - f[m|bit]` can go
  negative, and `(-3) % MOD` is `-3`, not `MOD-3`. Always
  `(x - y + MOD) % MOD` — this is the toolkit's `sub` helper.
- **The sweep test is "bit is clear", for both transforms.** Superset
  aggregation moves *down* the mask order (`m` pulls from `m | bit`).
  Using the submask form `(m & bit) != 0` computes the OR problem
  instead and still prints `n+1` plausible numbers.
- **Print `n + 1` values, starting at `k = 0`.** The empty subset is
  never counted, but `k = 0` is an ordinary answer — the largest one in
  the sample. And `aᵢ = 0` is legal: a zero forces `AND = 0` for every
  subset containing it, so the frequency table needs a slot for it.
- **Size by `n`, not by `10⁹`.** The constraint `aᵢ ≤ n` is the reason
  an `O(2^b · b)` solution exists at all. A reflex `B = 30` here would
  be `3.2·10¹⁰` operations and a 4 GB allocation.

## 8. Interview angle

- **The move is "exactly → at least → inclusion–exclusion".** Say it in
  that order. "Exactly" is almost always hard, "at least" is usually a
  one-liner, and the lattice Möbius transform is the bridge back. The
  pattern shows up far outside bit problems.
- **Expect "why does `AND` make the at-least count so easy?"** Because
  `AND(S) ⊇ k` decomposes into an independent per-element test, so the
  qualifying elements form a set and every non-empty subset of it
  works — hence `2^c − 1`. `OR` has the mirror property (subset zeta
  instead of superset); `SUM` has neither, which is why subset-sum is
  a different, harder animal.
- **The follow-up is usually XOR**: "count subsets with `XOR = k`."
  `AND`/`OR` monotonicity is gone, so the technique changes entirely —
  build a **linear basis** over `GF(2)` by Gaussian elimination, and if
  the basis has rank `r` then every reachable value is hit by exactly
  `2^(n−r)` subsets. Knowing which of the three tools fits which
  operator is the real signal here.
- **Transfers to** LC 2044, LC 1178, and any "count over all subsets"
  problem where the predicate is monotone in the bits.
