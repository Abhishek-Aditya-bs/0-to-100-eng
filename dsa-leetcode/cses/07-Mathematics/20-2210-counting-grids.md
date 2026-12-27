# 20. Counting Grids

> **CSES 2210** · [Task page](https://cses.fi/problemset/task/2210)
> **Difficulty** ★★★★☆ · **Pattern** Burnside over square rotations
> **LeetCode cousin** none — pure CP (group-theoretic counting)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

Count the `n × n` grids whose cells are each black or white, where two
grids are the *same* grid if one can be rotated (by 0°, 90°, 180° or
270°) into the other. Print the count mod `10⁹ + 7`.

**Input.** One line with one integer `n`.

**Output.** One integer — the number of distinct grids, mod `10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` (side) | `1 ≤ n ≤ 10⁹` |
| colours | 2 (black / white) |
| symmetry | the 4 rotations (no reflections) |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
4

Output:
16456
```

There are `2¹⁶ = 65536` painted 4×4 grids; rotation collapses them
into 16456 classes.

## 2. What is really being asked

**Same lemma as the necklace problem, different group.** File 19 acted
with the `n` rotations of a circle; here the group is the four
rotations of a square, and it has size 4 no matter how large `n` gets.
That is the whole reason `n ≤ 10⁹` is survivable.

**`n` only enters through exponents.** The answer is a sum of four
powers of 2, and each exponent is "how many orbits does this rotation
cut the `n²` cells into". Nothing in the program ever allocates a
grid, loops over cells, or looks at a colouring.

**The only real work is cycle counting.** For each of the four
rotations, count the orbits of cells. A colouring survives a rotation
exactly when it is constant on every orbit, so `Fix(g) = 2^(orbits)`.

**Watch the parity of `n`.** Odd `n` has a centre cell that every
rotation fixes; that single cell is what turns clean divisions into
ceilings.

## 3. Brute force

Enumerate all `2^(n²)` colourings. For each, generate its four
rotations, keep the lexicographically smallest as a canonical form,
and count distinct canonical forms in a hash set.

**Cost.** Time `O(2^(n²) · n²)`, space `O(2^(n²))`.

```
n = 4  ⇒  2¹⁶ = 65 536 grids × 64 cells ≈ 4·10⁶ ops — instant
n = 5  ⇒  2²⁵ ≈ 3.4·10⁷ grids          ≈ 10⁹ ops  — ~10 s
n = 6  ⇒  2³⁶ ≈ 7·10¹⁰ grids                      — hopeless
n = 10⁹ ⇒ 2^(10¹⁸)
```

It dies at `n = 6`, ten thousand times short of the limit. Useful for
one thing only: checking the closed form on `n = 1..5`, which is
exactly what you should do before submitting.

## 4. Optimal approach

**Step 1 — the rotation map.** With 0-indexed `(row, col)`, a 90° turn
sends `(r, c) → (c, n−1−r)`. Apply it four times and you are back.

**Step 2 — orbits under 90°, even side.**

```
  n = 4, rotate 90°: (r,c) → (c, 3−r)

  ┌───┬───┬───┬───┐
  │ A │ B │ C │ A │
  ├───┼───┼───┼───┤
  │ C │ D │ D │ B │   4 orbits, each of size 4
  ├───┼───┼───┼───┤   ⇒ Fix(90°) = 2⁴ = 16
  │ B │ D │ D │ C │
  ├───┼───┼───┼───┤
  │ A │ C │ B │ A │
  └───┴───┴───┴───┘
```

Every cell sits in a 4-cycle, so the orbit count is `n²/4`.

**Step 3 — orbits under 90°, odd side.**

```
  n = 3, rotate 90°:

  ┌───┬───┬───┐
  │ A │ B │ A │   A : the 4 corners       → 1 orbit
  ├───┼───┼───┤   B : the 4 edge middles  → 1 orbit
  │ B │ c │ B │   c : the centre, alone   → 1 orbit
  ├───┼───┼───┤
  │ A │ B │ A │   3 orbits = (9 + 3)/4
  └───┴───┴───┘
```

The centre is its own orbit of size 1; the other `n²−1` cells split
into 4-cycles. So the count is `(n²−1)/4 + 1 = (n²+3)/4`.

**Step 4 — one formula for both parities.**

```
orbits(90°) = orbits(270°) = (n² + 3) / 4     integer division
orbits(180°)                = (n² + 1) / 2     integer division
orbits(0°)                  =  n²
```

**Read it as:** integer division with a `+3` or `+1` nudge is the
ceiling, and the ceiling is exactly what the lone centre cell adds.

- `n²` — total cells, up to `10¹⁸`
- `orbits(g)` — number of cell cycles the rotation `g` induces

For even `n`, `n²` is a multiple of 4, so the nudges vanish. For odd
`n`, `n² ≡ 1 (mod 4)` and each nudge contributes the centre.

**Step 5 — Burnside.**

```
grids = ( 2^(n²) + 2·2^((n²+3)/4) + 2^((n²+1)/2) ) / 4
```

**Read it as:** identity, plus the two quarter-turns (equal by
symmetry), plus the half-turn, averaged over the group of size 4.

**Worked example, the sample (n = 4).**

```
 2^16                = 65536
 2 · 2^((16+3)/4=4)  = 2 · 16 =  32
 2^((16+1)/2 = 8)    =          256
                       ─────────────
                 sum  =        65824
                65824 / 4      = 16456   ✓
```

**Step 6 — the exponents are the size trap.** `n² = 10¹⁸` at the top
end, which fits a signed `long` (`< 9.2·10¹⁸`) but never an `int`.
Binary exponentiation eats it in ~60 squarings, so no Fermat exponent
reduction is needed — just pass the `long` straight to `power` from
00-Java-Toolkit.md §6.

**Invariant.** The program holds only four residues; no array, no
loop over cells, so the running time is independent of `n`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long n = io.nextLong();
        long nn = n * n;                  // up to 10^18, needs long
        long f0 = power(2, nn, MOD);              // identity
        long f90 = power(2, (nn + 3) / 4, MOD);   // 90 and 270
        long f180 = power(2, (nn + 1) / 2, MOD);  // half turn
        long sum = (f0 + 2 * f90 + f180) % MOD;
        long ans = sum * power(4, MOD - 2, MOD) % MOD;
        io.println(ans);
        io.flush();
    }

    static long power(long b, long e, long m) {
        long r = 1; b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Canonicalise all | `O(2^(n²)·n²)` | `O(2^(n²))` | dies at `n = 6` |
| Burnside, `O(1)` | `O(log n²)` | `O(1)` | ~180 mults — AC |

The optimal column is not a typo: the work is four `power` calls of
about 60 squarings each, total under a microsecond, for every `n` from
1 to `10⁹`.

## 7. Gotchas

- **`n * n` must be `long`.** `n = 10⁹` gives `10¹⁸`; computing it as
  `int * int` wraps to garbage and the program prints a plausible,
  wrong number — the worst kind of bug on a judge.
- **Ceilings, not floors.** `n²/4` and `n²/2` are correct only for
  even `n`. The `+3` and `+1` are the centre cell of an odd grid; drop
  them and every odd `n` is wrong (check `n = 1`: must print 2).
- **Two quarter-turns, not one.** 90° and 270° have identical orbit
  counts, so the term is doubled. Forgetting the factor 2 gives
  `(65536+16+256)/4`, which is not even an integer.
- **Divide by 4 with Fermat.** `sum / 4` on residues is meaningless;
  use `inv(4) = 4^(p−2)`. `4` and `10⁹+7` are coprime, so it exists.
- **No reflections here.** The statement rotates only. If you reach
  for the dihedral group of size 8 you will under-count; read the
  statement twice before choosing the group.

## 8. Interview angle

- The probe is **"your group is now tiny but your set is astronomical
  — does Burnside still apply?"** Yes: the lemma averages over the
  *group*, so cost scales with `|G|`, not `|X|`. Saying that out loud
  is the whole insight.
- The follow-up is **"add reflections"** — the dihedral group of order
  8 adds two axis flips (`2^(n(n+1)/2)` each) and two diagonal flips
  (`2^(n(n+1)/2)` as well), then you divide by 8.
- Expect **"verify it"** — brute force `n = 1..5`, compare, and say so.
  Willingness to test a closed form against enumeration is a stronger
  signal than the derivation itself.
- Same skeleton as counting colourings of a cube's faces, tilings up to
  symmetry, and chemistry-style isomer counts.
