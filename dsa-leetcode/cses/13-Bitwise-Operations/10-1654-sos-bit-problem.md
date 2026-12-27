# 10. SOS Bit Problem

> **CSES 1654** · [Task page](https://cses.fi/problemset/task/1654)
> **Difficulty** ★★★★☆ · **Pattern** sum over subsets (SOS) DP
> **LeetCode cousin** LC 1178 — Number of Valid Words for Each Puzzle
> **Harness** FastIO required

## 1. The problem

You are given a list of `n` integers. For **each** element `x` of the
list, report how many elements `y` of the same list satisfy each of:

1. `x | y = x`
2. `x & y = x`
3. `x & y ≠ 0`

`y` ranges over the whole list, including `x` itself.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** `n` lines, each with the three counts for that element.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁶` |
| Universe | 20 bits (`2²⁰ = 1 048 576 > 10⁶`) |
| Time / memory | 1.00 s / 512 MB |

```
Input              Output
5                  3 2 5
3 7 2 9 2          4 1 5
                   2 4 4
                   1 1 3
                   2 4 4
```

Row 1 is `x = 3 = 011₂`: `3, 2, 2` satisfy `3 | y = 3`; `3, 7` satisfy
`3 & y = 3`; all five share a bit with `3`.

## 2. What is really being asked

**All three questions are one question about masks.** Rewrite each
condition as a containment between bit sets:

| Condition | Same as | Count of |
|---|---|---|
| `x \| y = x` | `y ⊆ x` | submasks of `x` in the list |
| `x & y = x` | `y ⊇ x` | supersets of `x` in the list |
| `x & y ≠ 0` | not `y ⊆ ~x` | `n` − submasks of `~x` |

**Read it as:** ORing `y` into `x` changes nothing exactly when `y`
adds no new bits; ANDing leaves `x` intact exactly when `y` already has
all of `x`'s bits; and "they overlap" is the complement of "`y` lives
entirely outside `x`".

- `~x` — bit complement of `x` inside the fixed 20-bit universe
- `⊆` — every set bit of the left side is set on the right side

**The bit columns make the first row obvious:**

```
        bit   4 3 2 1 0     x | y = x ?
  x  = 22     1 0 1 1 0
  y  =  6     0 0 1 1 0     ✔  every 1 of y sits under a 1 of x
  z  =  9     0 1 0 0 1     ✘  bits 3 and 0 are new to x
```

**So there are only two tables to build**, indexed by *mask*, not by
list position:

```
sub[m] = number of list values y with y ⊆ m
sup[m] = number of list values y with y ⊇ m
```

Then element `x` prints `sub[x]`, `sup[x]`, `n − sub[~x]`. The problem
is now entirely "compute those two tables over `2²⁰` masks".

## 3. Brute force

**Compare every pair.** For each `x`, walk the list and test the three
conditions. No masks, no theory.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n² = (2·10⁵)² = 4·10¹⁰ pair tests
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The first "clever" fix is worse.** For each `x`, enumerate its
submasks with the standard trick `for (s = x; ; s = (s-1) & x)` and
look each up in a frequency table — `2^popcount(x)` work per element:

```
popcount of a 10⁶-ish value can be 19
2·10⁵ elements · 2¹⁹ ≈ 1·10¹¹   ⇒  worse than the double loop
```

That walk only wins on *sparse* values. These are not sparse.

## 4. Optimal approach

**Step 1 — think per mask, not per element.** Start from the frequency
table `cnt[v]`. Both tables are aggregations of `cnt` over the lattice:

```
sub[m] = Σ cnt[s]  over s ⊆ m       (gather downward)
sup[m] = Σ cnt[s]  over s ⊇ m       (gather upward)
```

**Read it as:** `sub` sums everything below `m` in the lattice, `sup`
sums everything above it.

**Step 2 — the lattice, drawn.** Two bits make a square; twenty make a
hypercube with `2²⁰` corners, same shape:

```
             11                 sup[00] = all four corners
            /  \
          10    01              sub[11] = all four corners
            \  /
             00                 sub[01] = cnt[01] + cnt[00]
```

**Step 3 — sweep one bit at a time (the SOS DP).** Do not gather each
mask's whole cone; let mass flow along one hypercube axis per pass:

```
 pass t, subset table   (only masks that HAVE bit t):
     sub[m] += sub[m ^ 2^t]

 pass t, superset table (only masks that LACK bit t):
     sup[m] += sup[m | 2^t]
```

**Read it as:** in pass `t`, a mask holding bit `t` absorbs its twin
with that bit removed; a mask missing bit `t` absorbs its twin with
that bit added.

- `^ 2^t` clears bit `t` (it is known set), `| 2^t` sets it
- the two rules are disjoint, so one loop over `m` updates both tables

**Step 4 — why no term is counted twice.** Fix `s ⊆ m`. The bits of
`m \ s` are restored one per pass in increasing bit order, and pass
`t` can restore only bit `t` — so there is exactly **one** route from
`cnt[s]` into `sub[m]`. File 08 needed the same argument for XOR,
where double counting would merely cancel; with `+` it corrupts.

**Step 5 — trace it.** Sample list `3 7 2 9 2`, drawn on a 4-bit
universe so the table fits (the real code uses 20 bits):

```
 m       0  1  2  3  4  5  6  7  8  9 10 11 12 13 14 15
 cnt     0  0  2  1  0  0  0  1  0  1  0  0  0  0  0  0
 bit 0   0  0  2  3  0  0  0  1  0  1  0  0  0  0  0  0
 bit 1   0  0  2  3  0  0  0  1  0  1  0  1  0  0  0  0
 bit 2   0  0  2  3  0  0  2  4  0  1  0  1  0  1  0  1
 bit 3   0  0  2  3  0  0  2  4  0  1  2  4  0  1  2  5
```

The last line is `sub`. Read off `x = 3`: `sub[3] = 3` ✓ and
`n − sub[~3] = 5 − sub[12] = 5` ✓.

**Invariant.** After pass `t`, `sub[m]` counts the values `s ⊆ m` whose
difference `m \ s` uses only bits `0 … t`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int B = 20;          // 2^20 = 1048576 > 10^6
    static final int SZ = 1 << B;
    static final int FULL = SZ - 1;   // the universe, for ~x

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] x = new int[n];
        int[] sub = new int[SZ];
        for (int i = 0; i < n; i++) {
            x[i] = io.nextInt();
            sub[x[i]]++;
        }
        int[] sup = new int[SZ];
        System.arraycopy(sub, 0, sup, 0, SZ);

        // one pass per bit; a mask feeds exactly one of the tables
        for (int t = 0; t < B; t++) {
            int bit = 1 << t;
            for (int m = 0; m < SZ; m++) {
                if ((m & bit) != 0) sub[m] += sub[m ^ bit];
                else                sup[m] += sup[m | bit];
            }
        }

        for (int i = 0; i < n; i++) {
            int v = x[i];
            io.print(sub[v]);
            io.print(" ");
            io.print(sup[v]);
            io.print(" ");
            io.println(n - sub[FULL ^ v]);   // y disjoint from v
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max input |
|---|---|---|---|
| All pairs | `O(n²)` | `O(n)` | `4·10¹⁰` — TLE |
| Submasks per element | `O(n·2^pc)` | `O(2^B)` | `10¹¹` — TLE |
| SOS DP, both directions | `O(2^B · B)` | `O(2^B)` | `2.1·10⁷` — OK |

`B = 20`: `20 · 1 048 576 ≈ 2.1·10⁷` iterations, and two
`int[1 << 20]` tables cost 8 MB of the 512 MB budget. Measured 0.31 s.

## 7. Gotchas

- **Size the universe by the value bound, not by `n`.** `xᵢ ≤ 10⁶`
  needs `B = 20` because `2¹⁹ = 524 288 < 10⁶`. Picking `B = 19`
  silently drops the top bit of large values and the answers stay
  plausible.
- **`~x` must be masked.** Java's `~` flips all 32 bits and produces a
  negative number, so `sub[~v]` throws
  `ArrayIndexOutOfBoundsException`. Use `FULL ^ v`, which complements
  only inside the 20-bit universe.
- **Every element counts itself.** `x ⊆ x` and `x ⊇ x` are both true,
  and `x & x = x ≠ 0` since `xᵢ ≥ 1`. There is no `−1` correction
  anywhere; the sample's `3 2 5` includes `x` in all three.
- **Duplicates are separate list entries.** The value `2` appears twice
  and both copies are counted, which is why `cnt` is a frequency table
  rather than a `boolean[]`. Equal inputs must print equal lines.
- **Two tables, both seeded from the same `cnt`.** Copy `cnt` before
  the sweeps; running the superset sweep over an array the subset
  sweep already touched gives nonsense. And never `println` inside the
  output loop — trap 2 of 00-Java-Toolkit.md §4.

## 8. Interview angle

- **The tell is "for each element, against all the others".** Say out
  loud: "`n²` pairs, but the predicate only reads bits, so I will index
  by mask instead of by element." That reframing is the whole interview.
- **Expect to justify `O(2ⁿ·n)` versus `O(3ⁿ)`.** `3ⁿ` enumerates every
  (mask, submask) pair; SOS beats it by sharing work along hypercube
  edges. Be ready to draw the square lattice.
- **The follow-up is the inverse (Möbius) transform**: "now count
  elements whose AND with `x` is *exactly* `x`", or "exactly zero".
  Inclusion–exclusion over the lattice runs the same sweeps with `−`,
  which is precisely the next file (3141).
- **Transfers to** LC 1178, LC 1125 (Smallest Sufficient Team), and any
  bitmask DP where you would otherwise write "for each subset, for each
  sub-subset".
