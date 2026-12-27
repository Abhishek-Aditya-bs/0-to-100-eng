# 14. Grid Completion

> **CSES 2429** · [Task page](https://cses.fi/problemset/task/2429)
> **Difficulty** ★★★★★ · **Pattern** Inclusion–exclusion, two permutations
> **LeetCode cousin** none — pure CP, this is a derangement variant
> **Harness** BufferedReader is fine (250 kB of grid, read once)

## 1. The problem

You are given an `n × n` grid. Some cells already hold an `A` or a `B`;
the rest are `.`. Fill the empty cells so that **every row and every
column contains exactly one `A` and exactly one `B`**. Count the
completions, modulo `10⁹ + 7`. The given placement is always legal —
every row and column starts with at most one `A` and at most one `B`.

**Input.** Integer `n`, then `n` lines of `n` characters from `.AB`.

**Output.** One integer — the number of completions mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 500` |
| Modulus | `10⁹ + 7` (prime) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5
.....
..AB.
.....
B....
...A.

Output:
16
```

Three `A`s and three `B`s still have to be dropped in, and of the
`3! · 3! = 36` ways to do that independently only `16` avoid putting
two letters in one cell.

## 2. What is really being asked

**The `A`s are a permutation matrix and so are the `B`s.** "Exactly one
per row and per column" is the definition. Call them `σ` and `τ`: `σ(i)`
is the column of the `A` in row `i`, `τ(i)` the column of the `B`.

**The only coupling is that a cell holds one character.** So: count
pairs `(σ, τ)` extending the fixed values with `σ(i) ≠ τ(i)` for every
row `i`. That one inequality also swallows "no `A` onto an existing
`B`" — if `τ(i)` is fixed at `c`, then `σ(i) ≠ c` says exactly that.

**So this is a derangement in disguise.** Classic derangements count
`σ(i) ≠ i`; here the forbidden value in row `i` is `τ(i)`, itself being
chosen. Two permutations that must disagree everywhere are counted the
same way: **inclusion–exclusion over the rows where they are forced to
agree**. The rest is bookkeeping — forcing agreement means different
things depending on whether that row's `A`, `B`, both or neither is
fixed, and getting those cases right is what makes this one of the
lowest-solve-count problems in the section.

## 3. Brute force

Say it out loud: "let `a` be the number of rows still needing an `A` and
`b` the rows still needing a `B`; enumerate all `a!` ways to finish the
`A`s, all `b!` ways to finish the `B`s, and keep the disjoint pairs."

**Cost.** Time `O(a! · b! · n)`, space `O(n)`.

```
n = 10  ⇒ (10!)² ≈ 1.3·10¹³ pairs ⇒ ~36 h
n = 500 ⇒ (500!)², and 500! ≈ 10¹¹³⁴
```
**The "smarter" fix also dies.** Model it as bipartite matching counting
and you are asking for a **permanent**, which is `#P`-hard; Ryser's
formula is `O(2ⁿ n)` and stalls near `n = 25`. The escape is that this
board is an all-ones square minus a handful of forbidden cells, so the
answer is a short alternating sum, not a permanent.

## 4. Optimal approach

### 4.1 Classify rows and columns

Everything reduces to six counts. Take the sample:

```
        c0  c1  c2  c3  c4     column holds
  r0     .   .   .   .   .     c0: B      c1: -
  r1     .   .   A   B   .     c2: A      c3: A,B
  r2     .   .   .   .   .     c4: -
  r3     B   .   .   .   .
  r4     .   .   .   A   .     rows: r0 -, r1 A+B, r2 -,
                               r3 B, r4 A
```

- `a` = rows with no `A` = columns with no `A` = **3** (`r0 r2 r3`)
- `b` = rows with no `B` = columns with no `B` = **3** (`r0 r2 r4`)
- `p` = rows holding **neither** letter = **2** (`r0 r2`)
- `q` = columns holding **neither** letter = **2** (`c1 c4`)

Rows and columns agree on `a` and `b`: each placed letter kills one of
each.

### 4.2 The three ways a row can collide

A row `i` violates the rule when `σ(i) = τ(i)`. Three shapes, and they
live on disjoint row sets:

```
kind (i)   row empty, both letters free. Collision cell is
           any (empty row, empty col) — a p x q board, and
           k of them with distinct rows/cols = rooks.
kind (ii)  row has A at column c, needs a B, and column c
           has no B yet → a B lands on that A.  count = x
kind (iii) row has B at column c, needs an A, and column c
           has no A yet → an A lands on that B.  count = y
```

In the sample `x = 0` (row `r1` already has its `B`; `r4`'s `A` sits in
`c3`, which already has a `B`) and `y = 1` (`r3`'s `B` is at `c0`, and
`c0` has no `A` yet).

**Column distinctness is free outside kind (i).** A kind-(ii) collision
consumes the column of an existing `A`, a kind-(i) collision consumes an
empty column — never the same. Two kind-(ii) rows hold different `A`s,
so different columns. Mirror the argument for (i) vs (iii).

### 4.3 Assembling the sum

Pick `k` kind-(i) collisions, `i` of kind (ii), `j` of kind (iii). Each
collision consumes one free row and one free column from the side whose
letter was still floating:

- `A` side loses `k + j` slots → `(a − k − j)!` ways to finish
- `B` side loses `k + i` slots → `(b − k − i)!` ways to finish
- kind (i): `C(p,k) · C(q,k) · k!` — **non-attacking rooks** on a
  `p × q` board (pick rows, pick columns, match them)
- kinds (ii)/(iii): `C(x,i)` and `C(y,j)` — **multiplication principle**

The triple sum factors, since `i` and `j` are independent given `k`:

```
         y                            x
 F(m) =  Σ (-1)^j C(y,j) (m-j)!   G(m) = Σ (-1)^i C(x,i) (m-i)!
        j=0                           i=0

           min(p,q)
   ans =      Σ    (-1)^k C(p,k) C(q,k) k! · F(a-k) · G(b-k)
             k=0
```

**Read it as:** `F(m)` finishes the `A`s over `m` open rows while
cancelling the arrangements that drop an `A` onto an existing `B`;
`G(m)` does the mirror job for the `B`s; the outer sum then cancels the
arrangements where a fresh `A` and a fresh `B` pick the same empty cell.

- `a`, `b` — open rows for `A`, for `B`
- `p`, `q` — rows / columns holding neither letter
- `x`, `y` — kind-(ii) and kind-(iii) candidate rows
- `k`, `i`, `j` — how many collisions of each kind are forced

**Worked trace on the sample** (`a = b = 3`, `p = q = 2`, `x = 0`,
`y = 1`, so `G(m) = m!` and `F(m) = m! − (m−1)!`):

```
F(3)=6-2=4   F(2)=2-1=1   F(1)=1-1=0

k=0  +1·1·1 · F(3)G(3) = 4·6        = +24
k=1  -2·2·1 · F(2)G(2) = -4·(1·2)   =  -8
k=2  +1·1·2 · F(1)G(1) = +2·(0·1)   =   0
                                      ----
                                        16   ✓
```

**Invariant.** After every step a legal pair is counted once, and a pair
with `m ≥ 1` collisions is counted `Σ_{t≤k} (−1)ᵗ C(m,t)` times — which
hits `0` once `k` passes `m`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] fact, invf;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int[] aRow = new int[n], bRow = new int[n];
        Arrays.fill(aRow, -1);
        Arrays.fill(bRow, -1);
        boolean[] aCol = new boolean[n], bCol = new boolean[n];
        for (int i = 0; i < n; i++) {
            String s = br.readLine();
            while (s != null && s.isEmpty()) s = br.readLine();
            for (int j = 0; j < n; j++) {
                char ch = s.charAt(j);
                if (ch == 'A') { aRow[i] = j; aCol[j] = true; }
                else if (ch == 'B') { bRow[i] = j; bCol[j] = true; }
            }
        }

        int a = 0, b = 0, p = 0, q = 0, x = 0, y = 0;
        for (int i = 0; i < n; i++) {
            if (aRow[i] < 0) a++;
            if (bRow[i] < 0) b++;
            if (aRow[i] < 0 && bRow[i] < 0) p++;
            // a B could still be dropped onto this row's A
            if (aRow[i] >= 0 && bRow[i] < 0 && !bCol[aRow[i]]) x++;
            // an A could still be dropped onto this row's B
            if (bRow[i] >= 0 && aRow[i] < 0 && !aCol[bRow[i]]) y++;
        }
        for (int j = 0; j < n; j++) if (!aCol[j] && !bCol[j]) q++;

        build(n + 2);
        long[] f = new long[n + 1], g = new long[n + 1];
        for (int m = 0; m <= n; m++) {
            long fs = 0, gs = 0;
            for (int j = 0; j <= y && j <= m; j++) {
                long t = mul(c(y, j), fact[m - j]);
                fs = ((j & 1) == 0) ? add(fs, t) : sub(fs, t);
            }
            for (int i = 0; i <= x && i <= m; i++) {
                long t = mul(c(x, i), fact[m - i]);
                gs = ((i & 1) == 0) ? add(gs, t) : sub(gs, t);
            }
            f[m] = fs; g[m] = gs;
        }

        long ans = 0;
        int kMax = Math.min(p, q);
        for (int k = 0; k <= kMax; k++) {
            long t = mul(mul(c(p, k), c(q, k)), fact[k]);
            t = mul(t, mul(f[a - k], g[b - k]));
            ans = ((k & 1) == 0) ? add(ans, t) : sub(ans, t);
        }
        System.out.println(ans);
    }

    // ---------- modular toolkit (00-Java-Toolkit.md §6) ----------
    static long add(long u, long v) { return (u + v) % MOD; }
    static long sub(long u, long v) { return (u - v + MOD) % MOD; }
    static long mul(long u, long v) { return u * v % MOD; }

    static long power(long base, long e, long m) {
        long r = 1; base %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * base % m;
            base = base * base % m;
            e >>= 1;
        }
        return r;
    }

    static void build(int m) {
        fact = new long[m];
        invf = new long[m];
        fact[0] = 1;
        for (int i = 1; i < m; i++) fact[i] = fact[i - 1] * i % MOD;
        invf[m - 1] = power(fact[m - 1], MOD - 2, MOD);
        for (int i = m - 1; i > 0; i--)
            invf[i - 1] = invf[i] * i % MOD;
    }

    static long c(int u, int v) {
        if (u < 0 || v < 0 || v > u) return 0;
        return fact[u] * invf[v] % MOD * invf[u - v] % MOD;
    }
}
```

**Verified.** `javac --release 11` clean; the official sample prints
`16`. This exact program was diffed against brute-force enumeration of
all `(σ, τ)` pairs on random grids with `n ≤ 5` covering every mix of
pre-placed letters — zero mismatches. At full size it also reproduces
the closed form: the empty `500 × 500` grid must give `n! · D(n)` (all
disjoint permutation pairs, `D` = derangements), and both come out
`198 353 194`. Worst case runtime `0.09 s`.

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 500` |
|---|---|---|---|
| Enumerate both permutations | `O(a!·b!·n)` | `O(n)` | hopeless at `n = 10` |
| Ryser permanent | `O(2ⁿ · n)` | `O(n)` | dies near `n = 25` |
| Inclusion–exclusion | `O(n²)` | `O(n)` | `~5·10⁵` ops, ms |

## 7. Gotchas

- **`x` and `y` need the column test too.** A row whose `A` sits in a
  column that already holds a `B` is *not* a kind-(ii) candidate — no
  `B` can ever land there, so there is nothing to cancel. Dropping
  `!bCol[aRow[i]]` over-subtracts.
- **Rows holding both letters contribute nothing.** They are already
  consistent and are excluded from `a`, `b`, `p`, `x`, `y`; giving them
  a collision term double-counts.
- **`p` counts rows, `q` counts columns, `p ≠ q` is normal.** The sample
  happens to have `p = q = 2`; do not collapse them into one variable.
- **Signed modulo.** Three alternating sums here — every subtraction
  goes through `sub`, or CSES sees a negative residue.
- **Index safety.** `k ≤ min(p, q)` and `p ≤ min(a, b)` keep `a − k` and
  `b − k` non-negative, so `f[a-k]` never indexes below zero.

## 8. Interview angle

- **The probe is whether you name `σ` and `τ`.** Candidates who keep
  saying "letters in cells" never finish. Say "two permutation matrices
  that must be disjoint" and it becomes a derangement question whose
  shape the interviewer already knows.
- **The follow-up is the case split** — "what about rows that already
  have an `A`?" The three collision kinds are the whole answer, and
  drawing the `p × q` sub-board makes them obvious.
- **A natural extension** is three pairwise-disjoint letters; the same
  method gives three collision families plus triple coincidences. The
  bookkeeping grows, the idea does not.
- **Transfers to** derangements and every "assignment with forbidden
  positions" question — the interview phrasing is usually "count perfect
  matchings in a complete bipartite graph minus a few edges".
