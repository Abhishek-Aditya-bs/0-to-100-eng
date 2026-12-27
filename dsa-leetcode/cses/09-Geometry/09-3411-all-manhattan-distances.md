# 09. All Manhattan Distances

> **CSES 3411** · [Task page](https://cses.fi/problemset/task/3411)
> **Difficulty** ★★★☆☆ · **Pattern** Per-axis sort, contribution counting
> **LeetCode cousin** Sum of Absolute Differences in a Sorted Array
> (LC 1685) — the same formula, one axis, reported per index
> **Harness** FastIO required

---

## 1. The problem

Given `n` points, print the sum of the Manhattan distances over **all
unordered pairs** of points.

**Input.** First line `n`; then `n` lines, each `x y`.
**Output.** One integer — the total.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x`, `y` | `-10⁹ ≤ x, y ≤ 10⁹` |
| Guarantee | all points distinct, no modulus |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5
1 1
3 2
2 4
2 1
4 5

Output
36
```

The ten pairs split cleanly: the `x` coordinates `1,3,2,2,4` contribute
`14` in total and the `y` coordinates `1,2,4,1,5` contribute `22`, and
`14 + 22 = 36`.

---

## 2. What is really being asked

**The sum decouples per axis — and that is the whole trick.** A finite
sum can be reordered freely, so

```
Σ (|Δx| + |Δy|)  =  Σ |Δx|  +  Σ |Δy|
```

**Read it as:** the total Manhattan distance is the total 1-D distance
along `x` plus the total 1-D distance along `y`, computed completely
independently. Two copies of one easy problem.

**Note the contrast with file 08.** The *maximum* Manhattan distance
does **not** decouple — `max(a+b) ≠ max a + max b` — which is why that
problem needed the 45° shear. `Σ` is linear, `max` is not. Reaching for
the rotation here is a real and common mistake.

**The 1-D problem is sort-then-count.** For sorted values `a₀ ≤ … ≤
a_{n−1}`, every pair contributes the distance between them, and that
distance is the sum of the gaps it straddles. Count each gap once,
multiplied by how many pairs cross it.

**The sting is the answer's size, not the algorithm.** `n²/4` pairs
each up to `2·10⁹` apart, on each of two axes:

```
2 · (10⁵ × 10⁵) × 2·10⁹  =  4·10¹⁹
Long.MAX_VALUE           =  9.223·10¹⁸
```

**Read it as:** two axes, `n²/4` pairs each, `2·10⁹` apart at worst —
about four times what a signed 64-bit integer can represent.

The true answer can be **four times larger than a `long` can hold.**
Java needs `BigInteger` (C++ needs `__int128`). This is the real
content of the problem.

---

## 3. Brute force

**The honest first idea: loop over every pair.** Two nested loops,
accumulate `|xi−xj| + |yi−yj|`. Nothing subtle, and it is exactly what
you say first in an interview.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n(n−1)/2 ≈ 2·10¹⁰ pairs
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

The decisive observation is that `2·10¹⁰` pairs is also the reason the
answer overflows: the pair *count* and the answer *magnitude* are the
same fact seen twice.

---

## 4. Optimal approach

**The picture: count gap crossings.** Lay the sorted values on a line.
A pair's distance is the total width of the gaps between them, so
instead of asking "how far is this pair", ask "how many pairs cross
this gap".

```
 sorted x :   1    2 2      3      4
              ●────●●──────●──────●
 gap width :    1   0   1      1
 crossed by :  1×4  2×3  3×2   4×1
 contributes:   4    0    6     4        total = 14
```

The gap after index `k` separates `k+1` values on the left from
`n−k−1` on the right, so exactly `(k+1)·(n−k−1)` pairs cross it.

**Read it as:** `Σ |Δx| = Σ over gaps of (width × crossings)`.

**Rearranged into per-element form.** Collect the terms by element
instead of by gap. Element `a_i` (0-based, sorted) is the right end of
`i` pairs and the left end of `n−1−i` pairs, so it enters with `+i` and
`−(n−1−i)`:

```
Σ |Δa|  =  Σ over i of  a_i · (2i − n + 1)
```

**Read it as:** each sorted value carries a fixed integer weight — how
many pairs it is the right end of, minus how many it is the left end
of — so one pass over the sorted array replaces all `n²/2` pairs.

Check on `x = [1,2,2,3,4]`, `n = 5`:

```
 i    0    1    2    3    4
 a    1    2    2    3    4
 c   -4   -2    0   +2   +4        c = 2i − n + 1
 a·c -4   -4    0   +6  +16        total = 14   ✓
```

**Use the per-element form in code, not the gap form.** A single gap
term reaches `2·10⁹ × 10¹⁰ = 2·10¹⁹` and overflows a `long` on its own.
A single per-element term is at most `n · 10⁹ = 2·10¹⁴`, which leaves
room to add thousands of them before any flush is needed.

**The steps.**

1. Read the points into two `int[]` arrays.
2. For each axis: shuffle, sort, then accumulate `a_i · (2i − n + 1)`
   into a `long`, flushing into a `BigInteger` every 8192 terms.
3. Add the two axis totals and print.

**Invariant.** After index `i` the running accumulator equals
`Σ_{p<q≤i} (a_q − a_p)`, the exact pairwise total over the prefix —
every term is added exactly once, with the correct sign.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] xs = new int[n];
        int[] ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = io.nextInt();
            ys[i] = io.nextInt();
        }
        io.println(pairSum(xs).add(pairSum(ys)));
        io.flush();
    }

    // sum over i<j of |a[i] - a[j]|, exact beyond 64 bits
    static BigInteger pairSum(int[] a) {
        int n = a.length;
        shuffle(a);                      // anti-quicksort (trap 4)
        Arrays.sort(a);
        BigInteger total = BigInteger.ZERO;
        long chunk = 0;
        for (int i = 0; i < n; i++) {
            // |term| <= n * 1e9 = 2e14
            chunk += (2L * i - n + 1) * a[i];
            if ((i & 8191) == 8191) {    // 8192 * 2e14 = 1.6e18
                total = total.add(BigInteger.valueOf(chunk));
                chunk = 0;
            }
        }
        return total.add(BigInteger.valueOf(chunk));
    }

    static void shuffle(int[] a) {
        Random rnd = new Random(987654321L);
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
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

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs | `O(n²)` | `O(n)` | `2·10¹⁰` — ~200 s, TLE |
| Sort + contributions | `O(n log n)` | `O(n)` | two sorts — passes easily |

The `BigInteger` work is `n/8192 ≈ 25` additions per axis. It is free;
the two sorts are the entire cost.

---

## 7. Gotchas

- **The answer overflows `long`.** Worst case `4·10¹⁹` against
  `Long.MAX_VALUE = 9.223·10¹⁸`. A pure-`long` solution is not "risky",
  it is wrong on a constructible input: `10⁵` points near `x = −10⁹`
  and `10⁵` near `x = +10⁹` already gives `2·10¹⁹` on the `x` axis
  alone.
- **Pick the per-element form, not the gap form.** `width × crossings`
  reaches `2·10¹⁹` in one term and overflows before you can flush it;
  `a_i · (2i−n+1)` maxes at `2·10¹⁴`.
- **`2L * i - n + 1`, with the `L`.** `(2i − n + 1) * a[i]` in pure
  `int` overflows at `2·10¹⁴`. Widen the coefficient, not the result.
- **Do not reach for the 45° shear.** That is file 08's trick for the
  *maximum*. Applying `u = x+y`, `v = x−y` to a sum gives the wrong
  answer, because `Σ max(…) ≠ max(Σ …)`.
- **Shuffle before `Arrays.sort(int[])`** — dual-pivot quicksort has an
  adversarial `O(n²)` worst case on `int[]` (toolkit trap 4).
- **`n = 1` prints `0`.** The coefficient is `2·0 − 1 + 1 = 0`, so the
  loop handles it with no special case. Do not add one.

---

## 8. Interview angle

- **The probe is "how big is the answer?"** An interviewer who set this
  wants to hear `n²/4 · range` before you write a line. Answering
  "about `4·10¹⁹`, so 64 bits is not enough" is the signal; the sorting
  is the easy half.
- **The follow-up is a query version.** "Now answer `q` queries: total
  distance from a given point to all others." Sort once, build prefix
  sums, binary search the query coordinate — `O(log n)` per query,
  same contribution identity.
- **The second follow-up is the median.** "Which point minimises the
  total distance to the rest?" The `x` median and the `y` median,
  independently, for exactly the same decoupling reason.
- **Transfers to LC 1685** (the per-index 1-D version) and to every
  "sum over all pairs" counting problem where sorting turns a quadratic
  count into a linear sweep of contributions.
