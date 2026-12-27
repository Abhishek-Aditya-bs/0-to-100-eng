# 21. Nested Ranges Count

> **CSES 2169** · [Task page](https://cses.fi/problemset/task/2169)
> **Difficulty** ★★★★☆ · **Pattern** Sort, then Fenwick over ends
> **LeetCode cousin** Count of Smaller Numbers After Self — LC 315
> **Harness** FastIO required

## 1. The problem

Given `n` ranges, count for each one **how many** other ranges it
contains, and **how many** other ranges contain it. Range `[a,b]`
contains `[c,d]` when `a ≤ c` and `d ≤ b`.

**Input.** First line: `n`. Then `n` lines with `x` and `y`.

**Output.** Two lines of `n` numbers each, in input order: first the
contains-counts, then the contained-by-counts.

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
2 0 0 0
0 1 0 1
```

`[1,6]` contains both `[2,4]` and `[3,6]`, hence `2`. Each of those
two is contained by exactly one range. `[4,8]` nests with nothing.

## 2. What is really being asked

**Problem 20 asked "any?", this one asks "how many?" — and that kills
the running min/max.** A suffix minimum settles existence in `O(1)`.
Counting the suffix elements below a threshold is a different query,
and it needs a structure you can build and interrogate at once.

**Sort by start ascending, end descending, and the problem becomes
one-dimensional.** After that sort, range `i` at position `p`
contains range `j` **exactly when** `j` sits after `p` and `y_j ≤ y_i`.
The start condition is automatic and the tie-break makes equal starts
behave. So the contains-count of `i` is:

```
holds(p) = #{ q > p  :  y_q ≤ y_p }
```

**Read it as:** count the ends after me that are no larger than mine.

- `q` — a position in the sorted order, not an input index
- `#{…}` — the size of the set described inside the braces

**That is the canonical inversion-count query.** Sweep right to left,
inserting each end into a Fenwick tree keyed by end value and asking
for the prefix count `≤ y_p` *before* inserting. The mirror sweep —
left to right, counting inserted ends `≥ y_p` — gives the
contained-by counts. Two passes, same tree.

## 3. Brute force

**The honest first idea.** For every ordered pair `(i, j)`, test
containment and increment two counters.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ pair tests
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

Worse than problem 20: there an early `break` at least helped on lucky
inputs. Counting forbids any early exit, so every one of the
`4·10¹⁰` pairs really is examined.

**The sort-only repair does not reach.** A running minimum end tells
you *whether* something nests, not how many; replacing it with "scan
the suffix and count" puts you back at `O(n²)`. What is needed is a
container over end values with insert and rank-query in `O(log n)`.

## 4. Optimal approach

Sort by start ascending, end descending. Compress the end values to
ranks. Then sweep twice with a Fenwick tree of counts.

```
sorted order (start asc, end desc)

  pos      0       1       2       3
  range  [1,6]   [2,4]   [3,6]   [4,8]
  end      6       4       6       8
  rank     2       1       2       3        ends {4,6,8} → {1,2,3}

pass A — right to left, ask BEFORE inserting
  p=3  tree {}        ends ≤ 8 : 0     holds = 0
  p=2  tree {3}       ends ≤ 6 : 0     holds = 0
  p=1  tree {3,2}     ends ≤ 4 : 0     holds = 0
  p=0  tree {3,2,1}   ends ≤ 6 : 2     holds = 2   ← [1,6]

pass B — left to right, ask BEFORE inserting
  p=0  seen 0  ends ≥ 6 : 0 − 0 = 0    held = 0
  p=1  seen 1  ends ≥ 4 : 1 − 0 = 1    held = 1
  p=2  seen 2  ends ≥ 6 : 2 − 1 = 1    held = 1
  p=3  seen 3  ends ≥ 8 : 3 − 3 = 0    held = 0
```

**Read it as:** the tree holds the ends already swept past; querying
before inserting is what excludes a range from counting itself.

- "ends ≥ v" is computed as `seen − (count of ends ≤ v−1)`, because a
  Fenwick tree answers prefix counts, not suffix counts
- `seen` is just the number of insertions so far, which is `p`

**The steps.**

1. Pack each range as `key = (x << 31) | (M − y)`, `M = 2³¹ − 1`, and
   sort a copy. Ascending keys are start ascending, end descending.
2. Recover the ends in sorted order and compress them to ranks
   `1 … u` by sorting a copy and removing duplicates.
3. Pass A: for `p = n−1 … 0`, set `holds[p] = query(rank[p])`, then
   `add(rank[p])`.
4. Pass B, with a fresh tree: for `p = 0 … n−1`, set
   `held[p] = p − query(rank[p] − 1)`, then `add(rank[p])`.
5. Binary-search each input range's key to find its sorted position
   and print the two lines in input order.

**Invariant.** In pass A, before position `p` is inserted, the tree
contains exactly the ends of positions `p+1 … n−1` — the ranges whose
start is `≥` this one.

**Why the reduction is exact.** Take `j ≠ i` with `i` containing `j`,
so `x_i ≤ x_j` and `y_j ≤ y_i`. If `x_i < x_j`, `j` sorts later. If
`x_i = x_j`, then `y_j ≤ y_i` and the ranges are not identical, so
`y_j < y_i` and the end-descending tie-break puts `j` later. Either
way `j` is in the suffix. Conversely, any `q > p` has `x_q ≥ x_p`, so
`y_q ≤ y_p` is enough for containment. The suffix count and the
containment count are the same number.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int u;
    static int[] bit;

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

        int[] ys = sy.clone();          // compress ends to ranks
        Arrays.sort(ys);
        u = 0;
        for (int i = 0; i < n; i++) {
            if (i == 0 || ys[i] != ys[i - 1]) ys[u++] = ys[i];
        }
        int[] rk = new int[n];
        for (int p = 0; p < n; p++) {
            rk[p] = Arrays.binarySearch(ys, 0, u, sy[p]) + 1;
        }

        int[] holds = new int[n];       // how many it contains
        bit = new int[u + 1];
        for (int p = n - 1; p >= 0; p--) {
            holds[p] = query(rk[p]);    // later ends <= mine
            add(rk[p]);
        }

        int[] held = new int[n];        // how many contain it
        bit = new int[u + 1];
        for (int p = 0; p < n; p++) {
            held[p] = p - query(rk[p] - 1);   // earlier ends >= mine
            add(rk[p]);
        }

        StringBuilder a = new StringBuilder();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int p = Arrays.binarySearch(srt, key[i]);
            char sep = i + 1 == n ? '\n' : ' ';
            a.append(holds[p]).append(sep);
            b.append(held[p]).append(sep);
        }
        io.print(a);
        io.print(b);
        io.flush();
    }

    static void add(int i) {
        for (; i <= u; i += i & -i) bit[i]++;
    }

    static int query(int i) {           // count of ranks 1..i
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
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
| All ordered pairs | `O(n²)` | `O(n)` | ~400 s, TLE |
| Sort + running extremes | `O(n log n)` | `O(n)` | wrong: yes/no only |
| Sort + Fenwick, two passes | `O(n log n)` | `O(n)` | ~90 ms |

## 7. Gotchas

- **Query before inserting, in both passes.** Insert first and every
  range counts itself: both output lines come out one too large —
  the bug that produces an almost-right answer.
- **Fenwick trees answer prefix counts only.** "How many ends are
  `≥ v`" must be rewritten as `seen − query(rank(v) − 1)`. Using
  `query(u) − query(rank(v))` silently drops the ends equal to `v`.
- **Dedupe while compressing.** `Arrays.binarySearch` on an array
  that still holds duplicates may return any matching index, giving
  two ranges with the same end two different ranks.
- **Reset the tree between passes.** `bit = new int[u + 1]` is one
  line; reusing pass A's tree adds `n` phantom entries.
- **Counts fit in `int`** (`n − 1 = 199 999`), but the packed sort
  key must stay a `long`. The sweeps are driven by the sorted
  position, recovered by binary-searching the distinct keys.

## 8. Interview angle

- **What is probed:** do you recognise 2-D dominance counting? "Sort
  one coordinate, Fenwick the other" is the standard weapon, and it
  separates people who memorised inversion counting from people who
  know why sorting one axis frees it.
- **The follow-up:** "do it with merge sort instead." Counting later
  elements that are smaller *is* the inversion count, so a merge sort
  accumulating during the merge gives the same `O(n log n)` with no
  compression. Offering both is the senior answer.
- **The second follow-up:** "the ranges arrive as a stream." The
  offline sort is gone; you need a balanced BST with subtree sizes —
  problem 19's order-statistic structure reappearing.
- **Transfers to:** LC 315 (Count of Smaller Numbers After Self), LC
  493 (Reverse Pairs), LC 327 (Count of Range Sum) and LC 354
  (Russian Doll Envelopes) — all "sort one axis, count on the other".
