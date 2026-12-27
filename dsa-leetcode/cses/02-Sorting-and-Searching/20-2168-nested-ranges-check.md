# 20. Nested Ranges Check

> **CSES 2168** · [Task page](https://cses.fi/problemset/task/2168)
> **Difficulty** ★★★☆☆ · **Pattern** Sort by start, sweep one extreme
> **LeetCode cousin** Remove Covered Intervals — LC 1288
> **Harness** FastIO required

## 1. The problem

Given `n` ranges, decide for each one whether it **contains** some
other range and whether it **is contained** by some other range.
Range `[a,b]` contains `[c,d]` when `a ≤ c` and `d ≤ b`.

**Input.** First line: `n`. Then `n` lines, each with `x` and `y`
describing the range `[x, y]`.

**Output.** Two lines of `n` values each, in input order. Line 1:
`1` if that range contains another, else `0`. Line 2: `1` if some
other range contains it, else `0`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| Endpoints | `1 ≤ x < y ≤ 10⁹` |
| Duplicates | no range appears twice |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
1 6
2 4
4 8
3 6

Output:
1 0 0 0
0 1 0 1
```

`[1,6]` swallows both `[2,4]` and `[3,6]`. `[4,8]` overlaps `[1,6]`
and `[3,6]` but nests with neither — overlap is not containment.

## 2. What is really being asked

**Containment is a 2-D comparison, and sorting removes one
dimension.** The test `a ≤ c and d ≤ b` compares two coordinates at
once, which is why the naive answer is a double loop. Sort the ranges
by start, and the first half of the test becomes free: everything
later in the order already has a start that is `≥` yours.

**Then only the end coordinate is left to look at.** After sorting by
start ascending, range `i` contains some other range exactly when
*some range after it* has an end `≤` its own end — that is, when the
**minimum end over the suffix** is `≤ yᵢ`. Symmetrically, `i` is
contained when the **maximum end over the prefix** is `≥ yᵢ`.

**Ties in the start need the right tie-break.** When two ranges share
a start, the one with the larger end contains the other. Break ties
by **end descending** and that case folds into the same two sweeps:
with equal starts the earlier range has the larger end, exactly as
the prefix and suffix tests assume.

## 3. Brute force

**The honest first idea.** Compare every pair. For each `i`, loop over
every `j ≠ i` and test both containment directions; stop early once
both flags for `i` are set.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

The early exit does not save it: on `n` disjoint ranges like
`[1,2], [3,4], [5,6], …` every inner loop runs to completion.

**The tell.** A pairwise predicate that splits into "one condition on
`x`" and "one condition on `y`" is begging to be sorted: sorting by
`x` collapses the first condition into "comes later in the array",
and the whole test becomes a single pass.

## 4. Optimal approach

Sort by start ascending, end descending. Then read the answer off a
suffix minimum and a prefix maximum of the end coordinate.

```
the four sample ranges on a number line

  1  2  3  4  5  6  7  8
  ├───────────────┤              [1,6]
     ├─────┤                     [2,4]
        ├────────┤               [3,6]
           ├───────────┤         [4,8]

sorted by start asc, end desc:

  pos      0       1       2       3
  range  [1,6]   [2,4]   [3,6]   [4,8]
  end      6       4       6       8

  suffix min of end (strictly after pos)   4   6   8   +∞
  end ≤ ? →  6≥4 YES   4≥6 no  6≥8 no   — no
  contains  →   1       0       0        0     ✓

  prefix max of end (strictly before pos) −∞   6   6    6
  end ≤ ? →   —       4≤6 YES  6≤6 YES  8≤6 no
  contained →   0       1        1        0     ✓
```

**Read it as:** everything to the right starts no earlier, so the
smallest end on the right decides containment; everything to the left
starts no later, so the largest end on the left decides being
contained.

- `+∞` / `−∞` — sentinels so the first and last positions need no
  special case
- the two `1`s in the second row land on the input's ranges 2 and 4,
  which is exactly the expected `0 1 0 1`

**The steps.**

1. Read each range and pack it as
   `key = (x << 31) | (M − y)` with `M = 2³¹ − 1`. Ascending order on
   this single `long` is "start ascending, end descending".
2. Sort a copy of the keys. Because no two ranges are identical, the
   keys are all distinct.
3. Recover the ends in sorted order: `y = M − (key & M)`.
4. Build `pre[p]` = max end over positions `< p` and `suf[p]` = min
   end over positions `≥ p`.
5. For each input range, binary-search its key to find its sorted
   position `p`, then emit `suf[p+1] ≤ yᵢ` and `pre[p] ≥ yᵢ`.

**Invariant.** At sorted position `p`, every position `> p` has a
start `≥` this one and every position `< p` has a start `≤` it — so
the start condition is already satisfied and only the end is tested.

**Why the packing is legal.** `x` and `y` are both below `2³¹`, so
`x << 31` and `M − y` sit in disjoint bit ranges of a 62-bit
non-negative `long`, and comparing packed values compares `x` first,
then `y` reversed. One `Arrays.sort` on a `long[]`: no comparator,
no boxing.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        final long M = (1L << 31) - 1;
        int[] y = new int[n];
        long[] key = new long[n];
        for (int i = 0; i < n; i++) {
            int xi = io.nextInt();
            y[i] = io.nextInt();
            // start ascending, end descending, in one long
            key[i] = ((long) xi << 31) | (M - y[i]);
        }

        long[] srt = key.clone();
        Arrays.sort(srt);

        int[] sy = new int[n];          // ends in sorted order
        for (int p = 0; p < n; p++) {
            sy[p] = (int) (M - (srt[p] & M));
        }

        int[] pre = new int[n + 1];     // max end before p
        int[] suf = new int[n + 2];     // min end from p on
        pre[0] = Integer.MIN_VALUE;
        for (int p = 0; p < n; p++) {
            pre[p + 1] = Math.max(pre[p], sy[p]);
        }
        suf[n] = Integer.MAX_VALUE;
        for (int p = n - 1; p >= 0; p--) {
            suf[p] = Math.min(suf[p + 1], sy[p]);
        }

        StringBuilder a = new StringBuilder();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int p = Arrays.binarySearch(srt, key[i]);
            a.append(suf[p + 1] <= y[i] ? '1' : '0');
            b.append(pre[p] >= y[i] ? '1' : '0');
            char sep = i + 1 == n ? '\n' : ' ';
            a.append(sep);
            b.append(sep);
        }

        io.print(a);
        io.print(b);
        io.flush();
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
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

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| All pairs | `O(n²)` | `O(n)` | ~400 s, TLE |
| Sort + two sweeps | `O(n log n)` | `O(n)` | ~60 ms |

## 7. Gotchas

- **Break start ties by end descending, not ascending.** With
  `[2,9]` and `[2,5]`, `[2,9]` must come first or the suffix-minimum
  test misses that it contains `[2,5]`. This is the single most
  common wrong answer on this problem.
- **`≤` and `≥`, not `<` and `>`.** Ranges sharing an endpoint still
  nest: `[1,6]` contains `[3,6]`. The sample's fourth range is `1` in
  the second line precisely because of the shared `6`.
- **A range must not compare against itself.** The suffix starts at
  `p+1`, the prefix ends at `p-1`. Include `p` in either and every
  range reports that it contains itself.
- **The uniqueness guarantee is load-bearing.** Identical ranges each
  contain the other, and one sort with one tie-break cannot express
  that symmetry. The statement rules them out; if an interviewer
  lifts the guarantee, add an explicit equality pass.
- **Overlap is not containment.** `[1,6]` and `[4,8]` share `[4,6]`
  and neither flag is set. The word "nested" is doing real work.
- **Answer in input order.** The sorted order is scaffolding; the
  binary search is what recovers the original position.

## 8. Interview angle

- **What is probed:** can you turn a 2-D dominance test into a 1-D
  sweep? Saying "sort by the first coordinate so it stops mattering,
  then the second coordinate is a running min/max" is the whole
  answer, and it generalises far past this problem.
- **The follow-up they always ask:** "what if two ranges are equal?"
  Have the answer ready — the tie-break can only order them one way,
  so equal ranges need a separate equality count.
- **The second follow-up:** "now count *how many* ranges each one
  contains." Running extremes no longer suffice and you need a
  Fenwick tree over compressed endpoints. That is problem 21, and it
  is the standard escalation from this one.
- **Transfers to:** LC 1288 (Remove Covered Intervals) is this exact
  sort and sweep; LC 354 (Russian Doll Envelopes) is the same
  sort-then-tie-break-descending trick with an LIS on top.
