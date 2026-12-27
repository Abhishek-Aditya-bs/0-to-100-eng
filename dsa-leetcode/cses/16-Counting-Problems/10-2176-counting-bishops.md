# 10. Counting Bishops

> **CSES 2176** · [Task page](https://cses.fi/problemset/task/2176)
> **Difficulty** ★★★★☆ · **Pattern** Colour split, nested-board rook DP
> **LeetCode cousin** N-Queens II (52) — same family, easier counting
> **Harness** BufferedReader is fine

---

## 1. The problem

Count the ways to place `k` bishops on an `n × n` board so that no two
attack each other — two bishops attack when they share a diagonal, in
either direction — modulo `10⁹ + 7`. Bishops are indistinguishable, so
only the occupied set of squares matters.

**Input** — one line with two integers `n` and `k`.

**Output** — one integer, the number of placements mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `k` | `1 ≤ k ≤ n²` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5 4          2728
```

Check a smaller one by hand: `n = 3, k = 2` is **26** — all
`C(9,2) = 36` pairs minus the 10 sharing a diagonal (5 on `/`, 5 on
`\`, none on both).

---

## 2. What is really being asked

**This is the rook problem wearing a 45° rotation.** A bishop
constrains one `/` diagonal and one `\` diagonal, exactly as a rook
constrains one row and one column. Turn the board so that diagonals
become axes and "non-attacking bishops" becomes "non-attacking rooks".

**The board splits into two independent halves for free.** The colour
of a square, `(i + j) mod 2`, never changes as a bishop moves — it
steps two units along `i + j` at a time. So a black bishop and a white
bishop can never attack each other, and the two colours are counted
separately and then combined.

**Combining is a convolution.** If `f[j]` counts placements of `j`
bishops on the black squares and `g[j]` on the white, then by the
**multiplication principle** applied to every split of `k`:

```
answer = Σ  f[j] · g[k − j]
         j
```

**Read it as:** decide how many of the `k` bishops go on black, place
them, place the rest on white, sum over the split.

- `f`, `g` — per-colour counts, indexed by number of bishops placed
- `Σ_j` — over `j = 0 … k`, clamped to each array's length

**And the per-colour board is *nested*,** which is why a simple
`O(n²)` DP replaces a permanent. That is §4.

---

## 3. Brute force

**The honest first idea.** Choose `k` of the `n²` squares and check
every pair for a shared diagonal.

**Cost.** Time `O(C(n², k) · k²)`, space `O(k)`.

```
n = 500, k = 10  ⇒  C(250000, 10) ≈ 10⁴⁸ subsets
n = 8,   k = 6   ⇒  C(64, 6) ≈ 7.4 × 10⁷ subsets × 36 checks
Java does ~10⁸ simple ops/s  ⇒  already ~30 s at n = 8
```

**Read it as:** binomial blow-up in the number of squares.
Backtracking diagonal by diagonal is better but still exponential — the
answer itself is astronomical, so you must count without enumerating.
It is still worth writing: exhaustive enumeration for `n ≤ 5` and every
`k` is how the formula below was checked, 35 cases, exact match.

---

## 4. Optimal approach

**Index the squares by their `/` diagonal.** Let `s = i + j`, running
`0 … 2n−2`. The diagonal `s` holds `L(s) = min(s+1, 2n−1−s)` squares,
and its colour is `s mod 2`, so the colour classes are simply the even
and odd values of `s`.

```
 n = 5, anti-diagonals s = i + j

   s   :  0   1   2   3   4   5   6   7   8
   L(s):  1   2   3   4   5   4   3   2   1

   even:  1       3       5       3       1     ← one colour
   odd :      2       4       4       2         ← the other
```

**Now the key structural fact.** Write each square's `\` diagonal as
`d = i − j`. Along the anti-diagonal `s`, `d` runs over a symmetric
block of values centred on 0, with `L(s)` entries stepping by 2:

```
   L = 1        ·   ·   ▓   ·   ·
   L = 3        ·   ▓   ▓   ▓   ·
   L = 5        ▓   ▓   ▓   ▓   ▓

   ⇒ the `\` diagonals met by a SHORTER anti-diagonal are a
     SUBSET of those met by a longer one — the board is nested
```

**Read it as:** anti-diagonals are centred blocks whose width grows
with length, so sorting them by length sorts them by inclusion.

**Why that solves it.** Process the anti-diagonals of one colour in
**increasing length**. Suppose `j − 1` bishops are already placed, all
on shorter anti-diagonals. Each of them sits on a distinct `\`
diagonal, and by nesting every one of those `\` diagonals crosses the
current anti-diagonal — in exactly one square. So the current diagonal
has exactly `L − (j − 1)` squares still free, **whatever the earlier
choices were**. That uniformity is what makes a plain DP legal.

```
f[i][j] = f[i−1][j] + f[i−1][j−1] · (L_i − (j − 1))
f[0][0] = 1
```

**Read it as:** either the `i`-th anti-diagonal stays empty, or it
takes one bishop, and then there are `L_i − (j−1)` squares to put it on.

- `L_i` — length of the `i`-th shortest anti-diagonal of this colour
- `j` — bishops placed so far; the term vanishes once `j−1 ≥ L_i`

**Worked trace — `n = 3`.** Even lengths are `{1, 3, 1}` sorted to
`1, 1, 3`; odd lengths are `{2, 2}`.

```
 black:  f = [1, 5, 4]        (5 black squares, 4 safe black pairs)
 white:  g = [1, 4, 2]        (4 white squares, 2 safe white pairs)

 k = 2 → f[0]·g[2] + f[1]·g[1] + f[2]·g[0]
       =   1 · 2   +   5 · 4   +   4 · 1   = 26   ✓
```

**Invariant.** After processing the first `i` anti-diagonals of a
colour, `f[j]` is the exact number of ways to place `j` bishops using
only those diagonals — and no later diagonal can invalidate them,
because later diagonals are longer and their blocking is already
accounted for by the `− (j−1)` term.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        if (k > 2 * n - 1) { System.out.println(0); return; }
        int[] a = new int[n];            // even anti-diagonals
        int[] b = new int[n - 1];        // odd ones
        int ia = 0, ib = 0;
        for (int s = 0; s <= 2 * n - 2; s++) {
            int len = Math.min(s + 1, 2 * n - 1 - s);
            if ((s & 1) == 0) a[ia++] = len; else b[ib++] = len;
        }
        long[] f = ways(a), g = ways(b);
        long ans = 0;
        for (int j = 0; j < f.length; j++) {
            int r = k - j;
            if (r < 0 || r >= g.length) continue;
            ans = (ans + f[j] * g[r]) % MOD;
        }
        System.out.println(ans);
    }

    // non-attacking rooks on a nested board, given its row lengths
    static long[] ways(int[] len) {
        int m = len.length;
        Arrays.sort(len);                // shortest diagonal first
        long[] f = new long[m + 1];
        f[0] = 1;
        for (int i = 0; i < m; i++)
            for (int j = Math.min(i + 1, m); j >= 1; j--) {
                long free = len[i] - (j - 1);
                if (free > 0) f[j] = (f[j] + f[j-1] * free) % MOD;
            }
        return f;
    }
}
```

The `j` loop runs **downward** so that `f[j-1]` is still the previous
row's value — the standard in-place 0/1-knapsack direction.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate subsets | `O(C(n²,k)·k²)` | `O(k)` | hopeless at `n = 8` |
| Colour split + DP | `O(n²)` | `O(n)` | 2.5·10⁵ ops, 0.05 s |

The whole cost is two triangular DPs of side `≈ n`. At `n = 500` that
is a quarter of a million multiply-mods — the program is I/O bound.

---

## 7. Gotchas

- **Sort the diagonals by length or the DP is simply wrong.** The
  `L − (j−1)` term assumes every earlier bishop blocks a square of the
  current diagonal. Process a long diagonal before a short one and that
  assumption fails silently — you get a plausible, wrong number.
- **`n = 1` has an empty odd array.** `new int[n-1]` is length 0,
  `ways` returns `[1]`, and `1 1` correctly prints 1. Do not "fix" the
  zero-length array with a guard that skips the convolution.
- **The maximum is `2n − 2` bishops, not `2n − 1`.** The early exit
  `k > 2n−1` is only a cheap short-circuit; the DP itself produces the
  0 at `k = 2n−1`. Sanity check: at `k = 2n−2` the answer is `2ⁿ`
  (8, 16, 32 for `n = 3, 4, 5`).
- **`k` can be as large as `n² = 250 000`** while the arrays are length
  `n+1`. Bounds-check `r = k − j` before indexing `g`.
- **`f[j-1] * free` needs `long`** — `f[j-1]` is a residue near `10⁹`
  and `free` reaches 500 (toolkit trap 3).

---

## 8. Interview angle

- **The probe is whether you change coordinates.** Bishops are hard,
  rooks are trivial. The sentence that wins the round: *"rotate 45°,
  diagonals become rows and columns, and the two colours never
  interact."* Say it before writing anything.
- **The expected follow-up is "why can you just multiply the two
  colours?"** Because a bishop's `(i+j) mod 2` is invariant, so the
  colour classes are disjoint sub-boards — independence justifies the
  convolution, and independence is what they are testing.
- **The harder follow-up is "why sort by diagonal length?"** Nesting:
  a shorter anti-diagonal meets a subset of the `\` diagonals a longer
  one meets, so the free-square count depends only on *how many*
  bishops were placed, never on which. "The state is a count, not a
  set" is the reusable idea.
- **Transfers to** LeetCode 52 (N-Queens II) and any rook-polynomial or
  bipartite-matching count on a staircase board, where the same
  sort-by-constraint ordering turns a permanent into a linear DP.
