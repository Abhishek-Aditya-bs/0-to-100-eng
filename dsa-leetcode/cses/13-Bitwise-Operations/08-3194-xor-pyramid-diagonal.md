# 08. Xor Pyramid Diagonal

> **CSES 3194** · [Task page](https://cses.fi/problemset/task/3194)
> **Difficulty** ★★★★★ · **Pattern** subset-XOR zeta transform (SOS)
> **LeetCode cousin** none — pure CP (LC 1178 shares the submask idea)
> **Harness** FastIO required

## 1. The problem

Same xor pyramid as the previous file: every number is the `XOR` of the
two numbers directly below it. Given the bottom row, print the
**leftmost element of every row**, from the bottom row up to the peak.

**Input.** Line 1: `n`. Line 2: `n` integers `a₁ … aₙ`, the bottom row.

**Output.** `n` integers — the left edge of the pyramid, bottom first.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ` | `1 ≤ aᵢ ≤ 10⁹` |
| Values to print | `n` |
| Time / memory | 1.00 s / 512 MB |

```
Input                  Output
8                      2 8 7 1 11 4 15 9
2 10 5 12 9 5 1 5
```

The marked column below is what is being printed — the pyramid's left
face read from the ground up:

```
r=7                  9  ◄
r=6                15  ◄  6
r=5              4  ◄ 11  13
r=4           11  ◄ 15   4   9
r=3            1  ◄ 10   5   1   8
r=2         7  ◄  6  12   9   8   0
r=1       8  ◄ 15   9   5  12   4   4
r=0    2  ◄ 10   5  12   9   5   1   5
```

## 2. What is really being asked

**One answer per row, and row `k` sees exactly the first `k+1` inputs.**
The leftmost cell `k` levels above the ground sits at the apex of the
sub-pyramid grown from `a₀ … a_k`. So by the previous file's argument,

```
d[k] = ⊕  a[i]      over all i with  C(k, i) odd
     = ⊕  a[i]      over all i with  (i & k) == i
```

**Read it as:** the `k`-th answer is the XOR of every bottom entry whose
index is a **submask** of `k`.

- `⊕` — bitwise XOR
- `(i & k) == i` — Lucas' theorem at `p = 2`, exactly as in file 07

**So this is a lattice problem, not a pyramid problem.** Treat indices
`0 … 2^b − 1` as subsets of `b` bits. You are given a value on every
subset and asked for, at every subset, the aggregate over all of its
subsets. That named object is the **zeta transform over the subset
lattice** — "sum over subsets", SOS — with `XOR` in place of `+`.

**And every bit is its own independent problem.** Nothing in the recipe
mixes bit `3` with bit `0`; the transform is applied to each bit-plane
separately and the planes are re-stacked at the end:

```
 k          0   1   2   3   4   5   6   7
 a[k]       2  10   5  12   9   5   1   5
 ---------------------------------------------
 bit 3      0   1   0   1   1   0   0   0
 bit 2      0   0   1   1   0   1   0   1
 bit 1      1   1   0   0   0   0   0   0
 bit 0      0   0   1   0   1   1   1   1
 ====   each row transformed on its own   ====
 bit 3      0   1   0   0   1   0   1   1
 bit 2      0   0   1   0   0   1   1   0
 bit 1      1   0   1   0   1   0   1   0
 bit 0      0   0   1   1   1   0   1   1
 ---------------------------------------------
 d[k]       2   8   7   1  11   4  15   9
```

In a `0/1` row the transform reads "is the number of ones over the
submasks of `k` odd?". Column `k = 6` has submasks `0, 2, 4, 6`; on the
bit-1 plane those hold `1, 0, 0, 0` — one `1`, odd, so `d[6]` has bit 1
set. It does: `15 = 1111₂`.

## 3. Brute force

**Build the whole pyramid and read the left edge.** Fold the row,
record the first element, repeat. Correct, thirty seconds to write.

**Cost.** Time `O(n²)`, space `O(n)`.

```
rows shrink 2·10⁵, 2·10⁵-1, …, 1
total XORs = n²/2 = (2·10⁵)² / 2 = 2·10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

The Lucas formula is the obvious rescue, so make sure the *next* idea
is costed before you write it: for each `k`, enumerate the submasks of
`k` directly.

```
Σ over all k < 2¹⁸ of 2^popcount(k)  =  3¹⁸  ≈  3.9·10⁸
Java ~10⁸ simple ops/s  ⇒  ~4 s  ⇒  still TLE
```

That `3^b` is the classic submask-enumeration bound (each bit is in the
mask, in the submask, or in neither). Better than `n²` — not enough.

## 4. Optimal approach

**Step 1 — do the `2^b` masks all at once.** Instead of asking each `k`
to gather its own submasks, let information flow up the lattice one bit
at a time. Sweep `b` times; sweep `t` handles bit `t` only:

```
bit 0:  001←000   011←010   101←100   111←110
bit 1:  010←000   011←001   110←100   111←101
bit 2:  100←000   101←001   110←010   111←011
```

**Read it as:** in sweep `t`, every mask that *has* bit `t` absorbs the
value of the same mask with bit `t` cleared.

- `x←y` means `d[x] ^= d[y]`, done in place
- masks without bit `t` are untouched in that sweep

**Step 2 — why this is exactly right, and never double-counts.** After
sweep `t`, `d[m]` holds the XOR of `a[s]` over the `s` that agree with
`m` on bits `t+1 …` and are ≤ `m` on bits `0 … t`. Each `s ⊆ m` is
reached along exactly one route — the bits of `m \ s` are dropped in
increasing bit order, one per sweep, never in another order — so no
term is XOR-ed in twice. (With `+` the same argument gives the ordinary
SOS DP; XOR would be fatally sensitive to double counting, and is not.)

**Step 3 — trace it on the sample.** `n = 8`, so `b = 3`:

```
 mask     0   1   2   3   4   5   6   7
 init     2  10   5  12   9   5   1   5
 bit 0    2   8   5   9   9  12   1   4
 bit 1    2   8   7   1   9  12   8   8
 bit 2    2   8   7   1  11   4  15   9   ← answer
```

Watch `d[7]`: `5 → 4 → 8 → 9`, picking up `a[6]`, then `{a[4],a[5]}`,
then `{a[0..3]}` — eight terms in three passes.

**Step 4 — size the lattice.** Choose the smallest `b` with `2^b ≥ n`;
entries `n … 2^b − 1` stay `0` and XOR-ing `0` changes nothing. At
`n = 2·10⁵` that is `b = 18`, `2¹⁸ = 262 144` — one `int[]` of 1 MB.

**Invariant.** At the start of sweep `t`, `d[m]` is the XOR of `a[s]`
over every `s ⊆ m` whose difference from `m` uses only bits `< t`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int b = 0;
        while ((1 << b) < n) b++;       // smallest b with 2^b >= n
        int size = 1 << b;
        int[] d = new int[size];        // slots >= n stay 0
        for (int i = 0; i < n; i++) d[i] = io.nextInt();

        // subset-XOR zeta: d[m] = XOR of a[s] over all s in m
        for (int t = 0; t < b; t++) {
            int bit = 1 << t;
            for (int m = 0; m < size; m++)
                if ((m & bit) != 0) d[m] ^= d[m ^ bit];
        }

        for (int k = 0; k < n; k++) {
            io.print(d[k]);
            io.print(k + 1 < n ? " " : "\n");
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
| Build every row | `O(n²)` | `O(n)` | `2·10¹⁰` ops — TLE |
| Submasks per `k` | `O(3^b)` | `O(n)` | `3.9·10⁸` ops — TLE |
| Zeta transform (SOS) | `O(2^b · b)` | `O(2^b)` | `4.7·10⁶` — instant |

`b = ⌈log₂ n⌉ = 18`. The winning loop runs `18 · 262 144` iterations of
one AND, one XOR and one store — under 10 ms in Java.

## 7. Gotchas

- **Round the array up to a power of two, not up to `n`.** Sizing `d`
  as `new int[n]` and looping `m < n` breaks the transform: a mask
  `m < n` can need a partner `m ^ bit` that is also `< n`, but the
  sweep must still visit masks in `[n, 2^b)` or the lattice has holes.
  Allocate `1 << b` and let the tail be zeros.
- **Direction matters.** `d[m] ^= d[m ^ bit]` when bit **is** set is the
  subset (downward-gathering) transform. Flipping the test to "bit is
  clear" computes the *superset* transform — a different answer, and a
  bug that still prints `n` plausible numbers.
- **`n = 1`** gives `b = 0`, `size = 1`, zero sweeps, and prints `a₁`.
  The `while` must be `(1 << b) < n`, not `<= n`, or `n = 1` allocates
  two slots and the loop runs a pointless sweep (harmless, but the same
  off-by-one at `n = 2¹⁷` doubles memory).
- **Do not `println` per value.** `2·10⁵` calls to `System.out.println`
  is trap 2 in 00-Java-Toolkit.md §4 — one `StringBuilder`, one flush.
- **Values stay `int`.** XOR of numbers `< 2³⁰` is `< 2³⁰`; no `long`,
  and no sign bit ever gets set.

## 8. Interview angle

- **The interviewer is testing whether you recognise SOS.** The tell is
  "for every mask, aggregate over its submasks". Say the words *subset
  zeta transform* and then justify `O(2ⁿ·n)` by the bit-sweep argument;
  quoting `3ⁿ` submask enumeration first shows you know both bounds.
- **The follow-up is almost always the inverse.** "Given `d`, recover
  `a`." Over `GF(2)` the Möbius transform is the *same loop* — XOR is
  its own inverse — which is a genuinely surprising fact worth
  volunteering. Over the integers you would subtract instead of add.
- **Second follow-up: "same question with `+` and answers mod p."**
  Identical loop with `+`, but now double-counting *would* be fatal, so
  you must be able to state the "one route per subset" argument.
- **Transfers to** LC 1178 (Number of Valid Words for Each Puzzle) and
  every "count supersets / submasks" problem; the very next file in
  this folder (1654) is the `+` version of this exact transform.
