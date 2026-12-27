# 28. Sorting Methods

> **CSES 1162** · [Task page](https://cses.fi/problemset/task/1162)
> **Difficulty** ★★★★☆ · **Pattern** Four permutation-distance formulas
> **LeetCode cousin** Minimum Number of Swaps to Sort (LintCode 995)
> **Harness** FastIO required

---

## 1. The problem

Given a permutation of `1, 2, …, n`, report the **minimum number of
steps** to sort it increasingly under each of four move sets:

1. swap two **adjacent** elements
2. swap **any two** elements
3. take any element and **move it to any position**
4. take any element and **move it to the front**

**Input** — line 1: `n`. Line 2: the `n` values.

**Output** — four numbers on one line, one per method, in that order.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| Values | a permutation of `1 … n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                    Output
8                        20 6 5 6
7 8 2 6 5 1 3 4
```

The array has `20` inversions; its permutation splits into `2` cycles,
so `8 − 2 = 6` free swaps; its longest increasing subsequence is
`2 3 4`, so `8 − 3 = 5` relocations; and only `7 8` already sit in the
right relative order at the top, so `8 − 2 = 6` moves to the front.

---

## 2. What is really being asked

**Classification first.** There is no unifying algorithm here — this is
four *separate* classical results stapled together, and the problem is
a memory test dressed as a coding test. Each sub-answer belongs to a
different earlier section:

| Method | The object it measures | Section |
|---|---|---|
| 1 adjacent swaps | inversion count | [05 — Range Queries](../05-Range-Queries/) |
| 2 free swaps | cycles of the permutation | [04 — Graph Algorithms](../04-Graph-Algorithms/) |
| 3 move anywhere | longest increasing subsequence | [03 — Dynamic Programming](../03-Dynamic-Programming/) |
| 4 move to front | longest in-order value suffix | ad hoc, `O(n)` |

**The shape every one of them shares.** All four are *"`n` minus how
much structure you can keep"*, or its dual *"count the local defects"*.
Once you name the thing a move can change by at most one, the bound
falls out and a matching strategy proves it tight. That is the whole
lesson of this problem, and it is why it is worth the length.

**Nothing here is a `BufferedReader` problem.** With `n = 2·10⁵` you
need the byte reader, an `int[]` Fenwick tree, and a `long` for the
inversion count — `n(n−1)/2` reaches `2·10¹⁰`.

---

## 3. Brute force

Two of the four have obvious quadratic answers, and both die together.

- **Inversions**: the double loop `for i for j>i if a[i]>a[j]`.
- **LIS**: the `O(n²)` DP `f[i] = 1 + max(f[j] : j<i, a[j]<a[i])`.

**Cost.** Time `O(n²)` each, space `O(n)`.

```
n  = 2·10⁵
n² = 4·10¹⁰ operations, twice over
Java ~10⁸ simple ops/s  ⇒  ~800 s  ⇒  TLE (limit 1.00 s)
```

Methods 2 and 4 have no quadratic temptation — they are already `O(n)`.
What *is* tempting, and wrong, is to sort method 2 by simulation
("repeatedly swap `a[i]` into place and count") without realising that
this is exactly the cycle decomposition; the simulation is `O(n)` and
correct, but if you cannot say *why* it is minimal you will not defend
it in an interview.

---

## 4. Optimal approach

Work the sample all four ways. `a = 7 8 2 6 5 1 3 4`.

### 4.1 Adjacent swaps = inversion count

An adjacent swap touches exactly one pair of elements, so it changes
the inversion count by exactly `±1`. The sorted array has `0`
inversions, so you need **at least** `inv` swaps. And whenever
`inv > 0` some adjacent pair is out of order, and swapping it drops
`inv` by one — so `inv` swaps always suffice. Minimum `= inv`.

Count it in `O(n log n)` with a Fenwick tree, scanning right to left
and asking "how many already-seen values are smaller than `a[i]`":

```
i     8  7  6  5  4  3  2  1
a[i]  4  3  1  5  6  2  8  7
new    0  0  0  2  3  1  6  6   → sum = 20
```

**Read it as:** when `a[i] = 5` is processed, the values `4, 3, 1` are
already to its right and two of them (`4`, `3`) are smaller — those are
two inversions owned by position `i`. Summing the column gives `20`.

### 4.2 Free swaps = `n` − (number of cycles)

Read the permutation as a function `i → a[i]` and follow the arrows:

```
 i:      1   2   3   4   5   6   7   8
 a[i]:   7   8   2   6   5   1   3   4

 cycle A: 1 → 7 → 3 → 2 → 8 → 4 → 6 → 1    (7 elements)
 cycle B: 5 → 5                            (1 element)

 c = 2   ⇒   n − c = 8 − 2 = 6
```

A transposition changes the cycle count by exactly `±1`: swapping two
elements of the same cycle splits it, swapping across two cycles merges
them. The identity has `n` cycles and we start with `c`, so you need
**at least** `n − c` swaps. And any cycle of length `ℓ ≥ 2` can be
destroyed by `ℓ − 1` swaps, giving `Σ (ℓᵢ − 1) = n − c`. Tight.

- `ℓᵢ` — the length of the `i`-th cycle
- fixed points are cycles of length `1` and cost nothing

### 4.3 Move anywhere = `n` − LIS

Whatever you never touch keeps its relative order, and the final array
is increasing, so the untouched elements form an **increasing
subsequence**. Hence at least `n − LIS` moves. Conversely, keep any
longest increasing subsequence in place and insert each other element
at its correct slot, one move each — `n − LIS` suffices.

```
7  8  2  6  5  1  3  4
      2        → 3 → 4      LIS = 3   ⇒  8 − 3 = 5
```

Compute the LIS in `O(n log n)` by patience sorting: keep `tail[k]` =
the smallest possible last value of an increasing subsequence of length
`k+1`, and binary-search each new value into it.

### 4.4 Move to front = `n` − (longest in-order value suffix)

This is the one people get wrong, and the small cases make it obvious.
Anything you move ends up **in front of everything you did not move**.
So the moved set must be the *smallest* values `{1 … k}`, and — since
the last element moved lands leftmost — you move them in the order
`k, k−1, …, 1`. The elements you keep are `{k+1 … n}` and they must
already appear in increasing order of position.

```
value   1  2  3  4  5  6  7  8
pos     6  3  7  8  5  4  1  2
                              ▲
        pos[7]=1 < pos[8]=2   ✔  keep 7, 8
        pos[6]=4 < pos[7]=1   ✘  stop

 keep = 2   ⇒   n − keep = 8 − 2 = 6
```

**Read it as:** walk down from value `n` while positions keep
*decreasing* as the value decreases; the length of that run is the
number of elements that never have to move.

**Invariant of the whole program.** Each of the four counters measures
a quantity that a single legal move of its own kind changes by at most
one, so "count the defects" and "minimum move count" coincide.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[] bit;

    static void add(int i) {
        for (; i <= n; i += i & -i) bit[i]++;
    }

    static int sum(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int[] a = new int[n + 1];
        int[] pos = new int[n + 2];
        for (int i = 1; i <= n; i++) {
            a[i] = io.nextInt();
            pos[a[i]] = i;
        }

        // (1) adjacent swaps = inversions
        bit = new int[n + 2];
        long inv = 0;
        for (int i = n; i >= 1; i--) {
            inv += sum(a[i] - 1);
            add(a[i]);
        }

        // (2) free swaps = n - (number of cycles)
        boolean[] seen = new boolean[n + 1];
        int cycles = 0;
        for (int i = 1; i <= n; i++) {
            if (seen[i]) continue;
            cycles++;
            for (int j = i; !seen[j]; j = a[j]) seen[j] = true;
        }

        // (3) move anywhere = n - LIS  (patience sorting)
        int[] tail = new int[n + 1];
        int len = 0;
        for (int i = 1; i <= n; i++) {
            int lo = 0, hi = len;      // first index, tail >= a[i]
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tail[mid] < a[i]) lo = mid + 1; else hi = mid;
            }
            tail[lo] = a[i];
            if (lo == len) len++;
        }

        // (4) move to front = n - (in-order value suffix length)
        int keep = 1;
        for (int v = n - 1; v >= 1; v--) {
            if (pos[v] < pos[v + 1]) keep++; else break;
        }

        io.print(inv);           io.print(' ');
        io.print(n - cycles);    io.print(' ');
        io.print(n - len);       io.print(' ');
        io.println(n - keep);
        io.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
        void print(char c)     { sb.append(c); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Quadratic inversions + LIS DP | `O(n²)` | `O(n)` | ~800 s — TLE |
| Fenwick + patience + 2 scans | `O(n log n)` | `O(n)` | ~7·10⁶ ops — instant |

`n log n ≈ 2·10⁵ · 18 ≈ 3.6·10⁶` for the Fenwick pass and the same
again for the LIS; methods 2 and 4 are plain `O(n)` walks.

---

## 7. Gotchas

- **`inv` must be a `long`.** `n(n−1)/2 = 2·10¹⁰` for `n = 2·10⁵` —
  ten times past `Integer.MAX_VALUE`. This is trap 3 in
  [00 — Java Toolkit](../00-Java-Toolkit.md), and the reversed
  permutation is the test that catches it.
- **Method 4 is directed.** "Move to front" has no inverse inside its
  own move set, so if you sanity-check it with BFS you must search the
  *reversed* graph. Searching forward from the identity silently gives
  a different (wrong) number.
- **The kept set in method 4 is the values `{k+1 … n}`, not a
  suffix of positions.** Indexing `pos[v]`, not `a[i]`, is the
  difference between a one-line loop and an hour of debugging.
- **LIS here is strictly increasing.** The input is a permutation so
  there are no ties, but use `lower_bound` (first `tail ≥ a[i]`) out of
  habit; `upper_bound` silently computes the non-decreasing LIS.
- **The cycle walk must not recurse.** A reversed permutation of
  `2·10⁵` is one huge cycle; the `for (int j = i; !seen[j]; j = a[j])`
  loop above is iterative on purpose (trap 5).
- **Print all four on one line, space separated.** A newline between
  them is a wrong answer.

---

## 8. Interview angle

- **What is probed:** whether "minimum swaps to sort" means *adjacent*
  or *arbitrary* to you. They are `20` and `6` on the same array, and
  conflating them is the single most common permutation mistake.
- **The follow-up they ask next:** *"prove the cycle formula."* Answer
  with the invariant: a transposition changes the cycle count by
  exactly one, the identity has `n` cycles, and a cycle of length `ℓ`
  is dismantled in `ℓ − 1` swaps. Lower bound and construction, both in
  two sentences.
- **Second follow-up:** *"what if the array has duplicates?"*
  Inversions and LIS survive with a tie-breaking rule; the cycle
  formula does not, because the permutation is no longer well defined
  until you fix which duplicate goes where.
- **Transfer:** the Fenwick inversion count is Count of Smaller Numbers
  After Self (315); the LIS pass is Longest Increasing Subsequence
  (300); the cycle walk is Couples Holding Hands (765) and Minimum
  Swaps to Group Elements. Four LeetCode problems, one page.
